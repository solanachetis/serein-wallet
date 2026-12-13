package app.serein.wallet.ui

import androidx.compose.ui.semantics.heading

import app.serein.wallet.core.TokenSafety

import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import app.serein.wallet.core.Txt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import app.serein.wallet.core.MarketCheck
import app.serein.wallet.core.Severity
import app.serein.wallet.core.Warning
import kotlin.math.roundToInt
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
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import app.serein.wallet.core.Programs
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
    val x = LocalExtra.current
    var showSetAside by remember { mutableStateOf(false) }
    // Pulling the list down reads the wallet again.
    PullToRefreshBox(isRefreshing = model.loading && snap != null, onRefresh = { model.refresh() }) {
        ScreenColumn {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Header(stringResource(R.string.tab_assets)) }
                if (snap != null && !model.masked) {
                    Text(
                        stringResource(R.string.home_24h, Fmt.usdSigned(snap.change24hUsd)),
                        style = MaterialTheme.typography.titleSmall,
                        color = when {
                            // No real move: grey, rather than a green "+$0.00".
                            kotlin.math.abs(snap.change24hUsd) < 0.005 -> MaterialTheme.colorScheme.onSurfaceVariant
                            snap.change24hUsd >= 0 -> x.positive
                            else -> x.negative
                        },
                    )
                }
            }
            if (snap == null) {
                if (model.loading) Busy(stringResource(R.string.home_reading))
                model.loadError?.let { ErrorBox(it, onRetry = { model.refresh() }) }
                return@ScreenColumn
            }
            val (main, risky) = snap.holdings.partition { it.counted || it.isSol }
            AllocationCard(model, snap.totalUsd, snap.pricesAt, main)
            model.loadError?.let { ErrorBox(it, onRetry = { model.refresh() }) }
            SectionTitle(stringResource(R.string.assets_yours), modifier = Modifier.padding(top = 4.dp))
            HoldingPanel(main, model.reported, model.masked) { model.open(Route.Token(it.key)) }
            if (risky.isNotEmpty()) {
                // Scams and tokens nobody buys: folded on one line, out of the way, still there to look at.
                Panel {
                    Row(
                        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(if (showSetAside) R.string.assets_hide else R.string.assets_show)) { showSetAside = !showSetAside }
                            .heightIn(min = 72.dp).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (risky.size == 1) stringResource(R.string.assets_set_aside_one) else stringResource(R.string.assets_set_aside_many, risky.size),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(stringResource(R.string.assets_set_aside_why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            stringResource(if (showSetAside) R.string.assets_hide else R.string.assets_show).uppercase(uiLocale()),
                            // Plain, not yellow: nothing here invites to open the scams.
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (showSetAside) {
                    Text(stringResource(R.string.assets_excluded_why), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HoldingPanel(risky, model.reported, model.masked) { model.open(Route.Token(it.key)) }
                }
            }
            Text(stringResource(R.string.assets_tap_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CoinGeckoCredit()
        }
    }
}

/** The total and how it splits: one slanted bar, the biggest token in yellow, the others in greys. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AllocationCard(model: WalletModel, total: Double, pricesAt: Long, main: List<Holding>) {
    val x = LocalExtra.current
    val valued = main.mapNotNull { h -> h.valueUsd?.takeIf { it > 0 }?.let { h.symbol to it } }.sortedByDescending { it.second }
    val sum = valued.sumOf { it.second }
    // Crumbs under 1 % are not drawn: they would show as "0 %" and push the bar past its end. They are counted in one quiet line.
    val (big, tiny) = valued.partition { sum > 0 && it.second / sum >= 0.01 }
    val parts: List<Pair<String?, Double>> = buildList {
        big.take(3).forEach { add(it.first to it.second / sum) }
        val rest = big.drop(3).sumOf { it.second }
        if (rest > 0) add(null to rest / sum)
    }
    val greys = listOf(0.62f, 0.4f, 0.24f)
    // Greys drawn from the text colour, so the bar shows on the dark card and on the white one alike.
    val ink = MaterialTheme.colorScheme.onSurface
    fun colorOf(i: Int) = if (i == 0) x.accent else ink.copy(alpha = greys[(i - 1).coerceAtMost(2)])
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FitText(if (model.masked) MASK_USD else Fmt.usd(total), MaterialTheme.typography.displayMedium, min = 32.sp, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text(
                (if (main.size == 1) stringResource(R.string.assets_count_one) else stringResource(R.string.assets_count_many, main.size)).uppercase(uiLocale()),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StaleNote(pricesAt, onRefresh = { model.refresh() })
        if (parts.isNotEmpty() && !model.masked) {
            Spacer(Modifier.height(12.dp))
            val colors = parts.indices.map { colorOf(it) }
            Spacer(
                Modifier.fillMaxWidth().height(12.dp).drawBehind {
                    val lean = size.height * 0.4f
                    val gap = 3.dp.toPx()
                    // The drawn parts share the width left after the gaps; a small part keeps a visible minimum,
                    // taken from the biggest so the bar always ends at the edge.
                    val usable = size.width - gap * (parts.size - 1)
                    val drawn = parts.sumOf { it.second }
                    val widths = parts.map { (usable * (it.second / drawn)).toFloat().coerceAtLeast(lean * 2f) }.toMutableList()
                    widths[0] -= widths.sum() - usable
                    var start = 0f
                    parts.forEachIndexed { i, _ ->
                        val end = start + widths[i]
                        drawPath(
                            androidx.compose.ui.graphics.Path().apply {
                                moveTo(start + lean, 0f); lineTo(end, 0f); lineTo(end - lean, size.height); lineTo(start, size.height); close()
                            },
                            colors[i],
                        )
                        start = end + gap
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    parts.forEachIndexed { i, (symbol, share) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).background(colors[i]))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "${symbol ?: stringResource(R.string.assets_other)} ${(share * 100).roundToInt().coerceAtLeast(1)}%",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (tiny.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (tiny.size == 1) stringResource(R.string.assets_tiny_one) else stringResource(R.string.assets_tiny_many, tiny.size),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HoldingPanel(list: List<Holding>, reported: Set<String>, masked: Boolean, onOpen: (Holding) -> Unit) {
    if (list.isEmpty()) return
    Panel {
        list.forEachIndexed { i, h ->
            if (i > 0) PanelDivider(inset = 70.dp)
            HoldingRow(h, h.mint in reported, masked) { onOpen(h) }
        }
    }
}

@Composable
private fun HoldingRow(h: Holding, reported: Boolean, masked: Boolean, onClick: () -> Unit) {
    val shown = h.counted || h.isSol
    val x = LocalExtra.current
    // The label says why: the person's own report first, then a known scam, then a plain doubt.
    val note: Pair<String, androidx.compose.ui.graphics.Color>? = when {
        reported -> stringResource(R.string.badge_reported) to x.negative
        h.verdict.why == TokenWhy.SCAM -> stringResource(R.string.badge_scam) to x.negative
        h.verdict.trust == TokenTrust.SUSPICIOUS || h.verdict.trust == TokenTrust.BLOCKED -> stringResource(R.string.badge_suspicious) to x.negative
        h.verdict.trust == TokenTrust.UNVERIFIED -> stringResource(if (shown) R.string.assets_thin else R.string.badge_unknown) to x.warn
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.assets_see, h.name), onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenLogo(h.image, h.symbol, size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildAnnotatedString {
                    append(if (masked) "$MASK ${h.symbol}" else Fmt.token(h.amount, h.symbol))
                    note?.let { (text, color) -> append(" · "); withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(text) } }
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(if (masked && shown) MASK_USD else h.valueUsd?.takeIf { shown }?.let { Fmt.usd(it) } ?: "—", style = MaterialTheme.typography.titleMedium)
            // No 24 h change known (CoinGecko has none for some tokens): nothing, rather than a dash that reads as "no value".
            if (shown && h.change24hPct != null) ChangeText(h.change24hPct, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun TokenScreen(model: WalletModel, key: String) {
    val h = model.snapshot?.holdings?.firstOrNull { it.key == key }
    val ctx = LocalContext.current
    ScreenColumn {
        Header(h?.name ?: stringResource(R.string.asset_default), onBack = { model.back() })
        if (h == null) {
            Text(stringResource(R.string.asset_gone), style = MaterialTheme.typography.bodyLarge)
            return@ScreenColumn
        }
        val wellKnown = h.mint in TokenSafety.KNOWN
        // The market check: comes with the wallet's last refresh for unknown tokens, read when the screen opens otherwise.
        var check by remember(h.mint) { mutableStateOf(h.check) }
        var checkError by remember { mutableStateOf<UserMessage?>(null) }
        var attempt by remember { mutableStateOf(0) }
        if (!h.isSol) LaunchedEffect(h.mint, attempt, model.demo) {
            val fresh = check?.let { System.currentTimeMillis() - it.checkedAt < TokenSafety.CHECK_MAX_AGE_MS } == true
            if (fresh && attempt == 0) return@LaunchedEffect
            checkError = null
            try {
                check = if (model.demo) app.serein.wallet.demo.Demo.check(h.mint) else withContext(Dispatchers.IO) { model.app.market.check(h.mint) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (check == null) checkError = Messages.of(e)
            }
        }

        val usd = h.valueUsd?.takeIf { h.counted || h.isSol }
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            TokenLogo(h.image, h.symbol, 56.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                when {
                    model.masked -> FitText(MASK_USD, MaterialTheme.typography.displaySmall, min = 24.sp)
                    usd != null -> {
                        FitText(Fmt.usd(usd), MaterialTheme.typography.displaySmall, min = 24.sp)
                        Text(Fmt.token(h.amount, h.symbol), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> FitText(Fmt.token(h.amount, h.symbol), MaterialTheme.typography.headlineSmall, min = 20.sp)
                }
            }
        }
        // Send or swap this token in one touch, only when it is held and not a suspected scam.
        val safe = h.verdict.trust != TokenTrust.SUSPICIOUS && h.verdict.trust != TokenTrust.BLOCKED && h.mint !in model.reported
        if (h.amount > 0 && safe) {
            val swappable = h.isSol || (h.counted && h.mint != Programs.WSOL_MINT)
            val paused = model.sendsPaused
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val send = stringResource(R.string.action_send)
                // While sends are paused, Send is not yellow; its screen says why if touched.
                if (paused) SecondaryButton(send, onClick = { model.open(Route.Send(tokenKey = h.key)) }, modifier = Modifier.weight(1f), icon = Icons.AutoMirrored.Filled.ArrowForward)
                else PrimaryButton(send, onClick = { model.open(Route.Send(tokenKey = h.key)) }, modifier = Modifier.weight(1f), icon = Icons.AutoMirrored.Filled.ArrowForward)
                if (swappable) SecondaryButton(stringResource(R.string.action_swap), onClick = { model.open(Route.Swap(mint = h.mint)) }, modifier = Modifier.weight(1f), icon = Icons.Filled.SwapHoriz)
            }
        }
        // One calm alert at the top, the most serious one: the figures below say the rest.
        val reportedByMe = h.mint in model.reported
        val marketWarnings = check?.let { TokenSafety.marketWarnings(it, wellKnown) }.orEmpty()
        val verdictWarning = if (h.verdict.trust != TokenTrust.KNOWN || reportedByMe) {
            val (title, why) = when {
                h.verdict.why == TokenWhy.SCAM -> Txt(R.string.badge_scam) to h.verdict.text()
                reportedByMe -> Txt(R.string.badge_reported) to Txt(R.string.safe_reported)
                h.verdict.trust == TokenTrust.UNVERIFIED -> Txt(R.string.chk_unknown_token) to h.verdict.text()
                else -> Txt(R.string.chk_suspicious) to h.verdict.text()
            }
            Warning(Severity.CAREFUL, title, why)
        } else null
        (marketWarnings.firstOrNull { it.severity == Severity.STOP } ?: verdictWarning ?: marketWarnings.firstOrNull())?.let { WarningBox(it) }

        // Too little money behind it, or no market at all: its price is not one you could sell at, so its line goes grey.
        val liquidity = check?.liquidityUsd
        val unreliable = !h.isSol && !wellKnown && (h.priceUsd == null || check?.listed == false || (liquidity != null && liquidity < 1_000))
        val coin = h.coinId
        val trusted = h.counted || h.isSol
        when {
            // Listed coins: CoinGecko's price across all markets. Other tokens: the line of their own trades on chain.
            coin != null && trusted -> PriceChartCard(model, "coin:$coin", h.priceUsd, unreliable = unreliable) { days ->
                if (model.demo) app.serein.wallet.demo.Demo.chart(coin, days) else model.app.market.chart(coin, days)
            }
            h.verdict.trust == TokenTrust.KNOWN || h.verdict.trust == TokenTrust.UNVERIFIED -> PriceChartCard(model, "mint:${h.mint}", h.priceUsd.takeIf { trusted }, onchain = true, unreliable = unreliable) { days ->
                if (model.demo) app.serein.wallet.demo.Demo.tokenChart(h.mint, days) else model.app.market.tokenChart(h.mint, days)
            }
            else -> InfoLine(stringResource(R.string.asset_no_chart))
        }
        if (!h.isSol) MarketHealthCard(check, checkError, wellKnown, marketWarnings.isEmpty()) { attempt++ }

        if (!h.isSol && h.mint !in TokenSafety.KNOWN) {
            SecondaryButton(
                stringResource(if (reportedByMe) R.string.asset_unreport else R.string.asset_report),
                onClick = { model.report(h.mint, !reportedByMe) },
                icon = if (reportedByMe) Icons.Filled.Undo else Icons.Filled.Flag,
            )
            Text(
                stringResource(R.string.asset_report_why),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!h.isSol) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The address itself in upright monospace, like every address.
                val short = Fmt.short(h.mint)
                val line = stringResource(R.string.asset_mint, short)
                val at = line.indexOf(short)
                Text(
                    buildAnnotatedString {
                        append(line)
                        if (at >= 0) addStyle(SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontStyle = androidx.compose.ui.text.font.FontStyle.Normal, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface), at, at + short.length)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                val label = stringResource(R.string.asset_address_label)
                RowAction(stringResource(R.string.copy), todo = true) { copy(ctx, label, h.mint) }
            }
        }
        CoinGeckoCredit()
    }
}

/** [key] names what is charted; [load] fetches 1, 7 or 30 days of it (called off the main thread). */
@Composable
private fun PriceChartCard(model: WalletModel, key: String, price: Double?, onchain: Boolean = false, unreliable: Boolean = false, load: (Int) -> Priced<List<Pair<Long, Double>>>) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(1 to stringResource(R.string.range_24h), 7 to stringResource(R.string.range_7d), 30 to stringResource(R.string.range_30d)).forEach { (d, label) ->
                // The old line goes while the new period loads, so it doesn't look stuck.
                Choice(label, selected = days == d, onClick = { if (days != d) { days = d; data = null; error = null } })
            }
            if (unreliable) {
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.chart_unreliable), style = MaterialTheme.typography.labelMedium, color = LocalExtra.current.warn)
            }
        }
        Spacer(Modifier.height(12.dp))
        val pts = data?.value
        when {
            error != null && pts == null -> ErrorBox(error!!, onRetry = { attempt++ })
            pts == null -> Busy(stringResource(R.string.chart_loading))
            pts.size < 2 -> Text(stringResource(R.string.chart_too_little), style = MaterialTheme.typography.bodyLarge)
            else -> {
                PriceChart(pts, days, unreliable)
                data?.let { if (it.stale) StaleNote(it.cachedAt) }
            }
        }
        if (unreliable) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.chart_unreliable_why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onchain) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.chart_onchain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * "Market health · CoinGecko": the score, then five facts in plain words. The warnings are not repeated here:
 * the most serious one is the calm alert at the top of the screen.
 */
@Composable
private fun MarketHealthCard(c: MarketCheck?, error: UserMessage?, wellKnown: Boolean, noWarning: Boolean, onRetry: () -> Unit) {
    val x = LocalExtra.current
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (stringResource(R.string.mc_title) + " · " + stringResource(R.string.mc_source)).uppercase(),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            c?.gtScore?.takeIf { c.listed }?.let { score ->
                val tint = when {
                    score >= 60 -> x.positive
                    score >= TokenSafety.LOW_SCORE -> x.warn
                    else -> x.negative
                }
                val cd = stringResource(R.string.mc_score_cd, score.toInt())
                Row(Modifier.semantics(mergeDescendants = true) { contentDescription = cd }, verticalAlignment = Alignment.Bottom) {
                    Text(score.toInt().toString(), style = MaterialTheme.typography.headlineSmall, color = tint)
                    Text("/100", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            c == null && error != null -> ErrorBox(error, onRetry = onRetry)
            c == null -> Busy(stringResource(R.string.mc_loading))
            !c.listed -> Text(stringResource(R.string.mc_not_listed_line), style = MaterialTheme.typography.bodyLarge)
            else -> {
                c.liquidityUsd?.let { Fact(stringResource(R.string.mc_liquidity), Fmt.usdShort(it)) }
                c.volume24hUsd?.let { Fact(stringResource(R.string.mc_volume), Fmt.usdShort(it)) }
                val top = c.topHolders.mapNotNull { it.pct }.maxOrNull()
                when {
                    top != null -> Fact(stringResource(R.string.mc_top1), Fmt.share(top))
                    c.top10Pct != null -> Fact(stringResource(R.string.mc_top10_fact), Fmt.share(c.top10Pct))
                }
                c.mintAuthority?.let { Fact(stringResource(R.string.mc_supply), stringResource(if (it) R.string.mc_supply_open else R.string.mc_supply_fixed)) }
                c.freezeAuthority?.let { Fact(stringResource(R.string.mc_freeze_fact), stringResource(if (it) R.string.mc_freeze_yes else R.string.mc_freeze_no)) }
                if (noWarning) {
                    Spacer(Modifier.height(8.dp))
                    InfoLine(stringResource(if (wellKnown) R.string.mc_well_known else R.string.mc_all_clear))
                }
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
fun PriceChart(points: List<Pair<Long, Double>>, days: Int, unreliable: Boolean = false) {
    var touched by remember(points) { mutableStateOf<Int?>(null) }
    val first = points.first().second
    val last = points.last().second
    val up = last >= first
    // An unreliable price is drawn grey and dotted: no green line that looks like a gain.
    val color = if (unreliable) MaterialTheme.colorScheme.onSurfaceVariant else if (up) LocalExtra.current.positive else LocalExtra.current.negative
    val shown = touched?.let { points[it] } ?: points.last()
    val longPattern = stringResource(R.string.chart_time_pattern_long)
    val fmt = DateTimeFormatter.ofPattern(if (days == 1) "HH:mm" else longPattern, uiLocale())
    val change = if (first > 0) (last - first) / first * 100 else 0.0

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
        drawPath(
            path, color,
            style = Stroke(width = 3.dp.toPx(), pathEffect = if (unreliable) PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())) else null),
        )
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
