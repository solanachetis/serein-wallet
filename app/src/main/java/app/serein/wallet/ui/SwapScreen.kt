package app.serein.wallet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.serein.wallet.LocalWalletHost
import app.serein.wallet.R
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.HttpStatusException
import app.serein.wallet.core.MarketCheck
import app.serein.wallet.core.Messages
import app.serein.wallet.core.Programs
import app.serein.wallet.core.Severity
import app.serein.wallet.core.TokenSafety
import app.serein.wallet.core.TokenTrust
import app.serein.wallet.core.TokenWhy
import app.serein.wallet.core.Txt
import app.serein.wallet.core.UserMessage
import app.serein.wallet.core.Warning
import app.serein.wallet.core.fromBaseUnits
import app.serein.wallet.core.toBaseUnits
import app.serein.wallet.data.FoundToken
import app.serein.wallet.data.Holding
import app.serein.wallet.data.Operations
import app.serein.wallet.data.Preview
import app.serein.wallet.data.SwapOrder
import app.serein.wallet.demo.Demo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The token on one side of a swap, as the swap needs it. */
private data class Side(
    val mint: String,
    val symbol: String,
    val decimals: Int,
    val price: Double?,
    val program: String = Programs.TOKEN.base58(),
    val image: String? = null,
    val name: String? = null,
)

private fun Holding.side() = Side(mint, symbol, decimals, priceUsd, tokenProgram ?: Programs.TOKEN.base58(), image, name)

/** Which side's token list is open over the swap form. */
private enum class Picker { GIVE, RECEIVE }

@Composable
fun SwapScreen(model: WalletModel, mint: String? = null) {
    val ctx = LocalContext.current
    val sender = LocalWalletHost.current
    val scope = rememberCoroutineScope()
    val snap = model.snapshot
    val owner = model.owner ?: return
    // Every token the wallet holds with a trusted price: you can only give what you have.
    val gives = snap?.holdings.orEmpty().filter { it.amount > 0 && (it.isSol || (it.counted && it.mint != Programs.WSOL_MINT)) }
    // From a reached alert: that token is given if the wallet holds it, otherwise picked on the receive side.
    val presetGive = mint?.let { m -> gives.firstOrNull { it.mint == m } }
    var giveKey by remember { mutableStateOf(presetGive?.key ?: gives.firstOrNull()?.key) }
    val give = gives.firstOrNull { it.key == giveKey } ?: gives.firstOrNull()
    // The token to receive: none until the person picks one, among their own tokens or any token on Solana.
    var chosen by remember { mutableStateOf<Side?>(null) }
    var chosenCheck by remember { mutableStateOf<MarketCheck?>(null) }
    var picker by remember { mutableStateOf(if (mint != null && presetGive == null) Picker.RECEIVE else null) }
    var accepted by remember { mutableStateOf(false) }
    val receive = chosen?.takeIf { it.mint != give?.mint }
    val wellKnown = receive != null && receive.mint in TokenSafety.KNOWN
    val receiveWarnings = chosenCheck?.takeIf { receive != null && !wellKnown }?.let { TokenSafety.marketWarnings(it, wellKnown = false) }.orEmpty()
    // Serein won't build a swap into a token whose market check says it can't be sold or has no market.
    val refused = receive != null && !wellKnown && (receiveWarnings.any { it.severity == Severity.STOP } || chosenCheck?.listed == false)
    var amountText by remember { mutableStateOf("") }
    val amount = Fmt.parseAmount(amountText)
    var order by remember { mutableStateOf<SwapOrder?>(null) }
    var quoting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UserMessage?>(null) }
    var preview by remember { mutableStateOf<Preview?>(null) }
    var warnings by remember { mutableStateOf<List<Warning>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var demoTried by remember { mutableStateOf(false) }
    var signature by remember { mutableStateOf<String?>(null) }
    var confirmed by remember { mutableStateOf<Boolean?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var receipt by remember { mutableStateOf<SwapReceipt?>(null) }

    // Back closes an open token list before it leaves the swap.
    BackHandler(enabled = picker != null) { picker = null }

    // A fresh price each time the amount or the tokens change (after a short pause in typing).
    LaunchedEffect(give?.key, receive?.mint, amount, attempt, refused) {
        order = null
        preview = null
        error = null
        if (give == null || receive == null || amount == null || refused) return@LaunchedEffect
        if (amount > give.amount) {
            error = Messages.INSUFFICIENT
            return@LaunchedEffect
        }
        delay(600)
        quoting = true
        try {
            val units = toBaseUnits(amount, give.decimals)
            val o = if (model.demo) {
                Demo.swapOrder(amount * (give.priceUsd ?: 0.0), receive.price ?: model.snapshot?.holding(receive.mint)?.priceUsd ?: 1.0, receive.decimals)
            } else {
                withContext(Dispatchers.IO) { model.app.swaps.order(give.mint, receive.mint, units, owner) }
            }
            if (o.transaction == null || o.outUnits == null) error = UserMessage(R.string.swap_none, R.string.swap_none_do)
            order = o
        } catch (e: Throwable) {
            error = if (e is HttpStatusException && e.code in 400..499 && e.code != 429) UserMessage(R.string.swap_none, R.string.swap_none_do) else Messages.of(e)
        } finally {
            quoting = false
        }
    }

    // After the swap: its receipt, with the actions anchored under the thumb.
    val done = receipt
    if (signature != null && done != null) {
        SwapDone(model, done, confirmed)
        return
    }

    ScreenColumn {
        val open = picker
        if (open != null && give != null) {
            Header(stringResource(if (open == Picker.GIVE) R.string.swap_pick_give else R.string.swap_pick_receive), onBack = { picker = null })
            if (open == Picker.GIVE) {
                GivePicker(gives, give.key, model.masked) { key -> giveKey = key; picker = null }
            } else {
                TokenFinder(model, mine = gives.filter { it.mint != give.mint }, exclude = give.mint) { side, check ->
                    chosen = side
                    chosenCheck = check
                    accepted = false
                    picker = null
                }
            }
            return@ScreenColumn
        }
        Header(stringResource(R.string.action_swap), onBack = { model.back() })
        if (model.sendsPaused && signature == null) {
            PausedBox(model)
            return@ScreenColumn
        }
        if (signature != null) {
            Done(
                confirmed = confirmed == true,
                title = stringResource(if (confirmed == true) R.string.swap_done_ok else R.string.swap_done_pending),
            )
            if (confirmed == null) Busy(stringResource(R.string.send_confirming))
            SecondaryButton(stringResource(R.string.act_solscan), icon = Icons.Filled.OpenInNew, onClick = { ctx.openUrl("https://solscan.io/tx/$signature") })
            PrimaryButton(stringResource(R.string.done), onClick = { model.back() })
            return@ScreenColumn
        }
        if (give == null) {
            Text(stringResource(R.string.send_empty_wallet), style = MaterialTheme.typography.bodyLarge)
            return@ScreenColumn
        }
        val x = LocalExtra.current
        Column {
            Card {
                SectionTitle(stringResource(R.string.swap_give))
                Spacer(Modifier.height(10.dp))
                TokenButton(give.symbol, give.name, give.image, stringResource(R.string.swap_choose)) { picker = Picker.GIVE }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = amountText, onValueChange = { amountText = it.take(18) }, singleLine = true,
                    suffix = { Text(give.symbol, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    textStyle = MaterialTheme.typography.displaySmall,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                    shape = Shape,
                    label = { Text(stringResource(R.string.swap_amount)) },
                    // The dollar value of what was typed, under the field it belongs to.
                    supportingText = amount?.let { a -> give.priceUsd?.let { { Text("≈ ${Fmt.usd(a * it)}", style = MaterialTheme.typography.bodyMedium) } } },
                )
                Spacer(Modifier.height(6.dp))
                // What the wallet holds, and what that is worth: the same line as in Send.
                Text(
                    stringResource(R.string.send_available, if (model.masked) "$MASK ${give.symbol}" else Fmt.token(give.amount, give.symbol) + (give.priceUsd?.let { " (${Fmt.usd(give.amount * it)})" } ?: "")),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // The turn from one token to the other, between the two cards.
            Box(Modifier.fillMaxWidth().height(14.dp).zIndex(1f), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.requiredSize(48.dp).clip(Shape).background(MaterialTheme.colorScheme.background).padding(4.dp).clip(Shape).background(x.cardHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.ArrowDownward, contentDescription = null, tint = x.accentText, modifier = Modifier.size(26.dp))
                }
            }
            Card {
                SectionTitle(stringResource(R.string.swap_receive))
                Spacer(Modifier.height(10.dp))
                TokenButton(receive?.symbol, receive?.name, receive?.image, stringResource(R.string.swap_choose)) { picker = Picker.RECEIVE }
                if (receive != null) {
                    Spacer(Modifier.height(12.dp))
                    val o = order
                    val out = o?.outUnits?.let { fromBaseUnits(it, receive.decimals) }
                    when {
                        quoting -> Text(stringResource(R.string.swap_quoting), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        out != null -> FitText("≈ ${Fmt.token(out, receive.symbol)}", MaterialTheme.typography.displaySmall, min = 22.sp)
                        else -> Text("—", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (receive != null && !wellKnown) {
            chosenCheck?.let { c -> CheckSummary(c) }
            receiveWarnings.forEach { WarningBox(it) }
            if (refused) WarningBox(Warning(Severity.STOP, Txt(R.string.swap_refused), Txt(R.string.swap_refused_why)))
        }
        // The dollar values above and the market check come from CoinGecko.
        CoinGeckoCredit()
        error?.let { ErrorBox(it) }
        val o = order
        if (o?.outUnits != null && amount != null && receive != null) {
            val out = fromBaseUnits(o.outUnits, receive.decimals)
            val solPrice = snap?.holding(Programs.WSOL_MINT)?.priceUsd
            Card {
                Fact(stringResource(R.string.swap_price), "1 ${give.symbol} ≈ ${Fmt.amount(out / amount)} ${receive.symbol}")
                val feePct = (o.feeBps ?: 0) / 100.0
                Fact(
                    stringResource(R.string.swap_service_fee),
                    if (feePct == 0.0) stringResource(R.string.swap_fee_none) else Fmt.amount(feePct) + stringResource(R.string.pct_unit) + (o.inUsd?.let { " (≈ ${Fmt.usd(it * feePct / 100)})" } ?: ""),
                )
                val underCent = stringResource(R.string.fee_under_cent)
                Fact(stringResource(R.string.act_fee), preview?.feeLamports?.let { l -> solPrice?.let { p -> if (l / 1e9 * p < 0.01) underCent else Fmt.usd(l / 1e9 * p) } } ?: stringResource(R.string.swap_fee_usually))
                o.priceImpactPct?.takeIf { it > 1 }?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.swap_impact, Fmt.pct(it).removePrefix("+")), color = x.warn, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (TokenSafety.KNOWN[receive.mint] == null) {
                WarningBox(Warning(Severity.CAREFUL, Txt(R.string.chk_unknown_token), Txt(R.string.swap_unknown_do)))
                // A token Serein doesn't know: the person says, once, that they take the risk.
                Row(
                    Modifier.fillMaxWidth().clip(Shape).toggleable(value = accepted, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = { accepted = it }).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = accepted, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.swap_accept_risk), style = MaterialTheme.typography.bodyLarge)
                }
            }
            val pv = preview
            if (pv == null) {
                PrimaryButton(stringResource(R.string.swap_check), busy = busy, enabled = TokenSafety.KNOWN[receive.mint] != null || accepted, onClick = {
                    scope.launch {
                        busy = true
                        error = null
                        try {
                            val p = if (model.demo) {
                                Demo.swapPreview(give.mint, amount, receive.mint, fromBaseUnits(o.outUnits!!, receive.decimals))
                            } else {
                                val tx = Operations.fromBase64(o.transaction!!)
                                model.app.operations.preview(owner, tx, listOf(receive.mint to receive.program))
                            }
                            val list = mutableListOf<Warning>()
                            p.refusal?.let { list += Warning(Severity.STOP, it.title, it.action) }
                            if (p.refusal == null && Operations.leavesMoreThanAsked(p, give.mint, amount, give.isSol)) {
                                list += Warning(Severity.STOP, Txt(R.string.send_odd_check), Txt(R.string.swap_odd_check_do))
                            }
                            if (p.refusal == null && p.into(receive.mint) <= 0 && receive.mint != Programs.WSOL_MINT) {
                                list += Warning(Severity.CAREFUL, Txt(R.string.swap_unseen), Txt(R.string.swap_unseen_do))
                            }
                            warnings = list
                            preview = p
                        } catch (e: Throwable) {
                            error = Messages.of(e)
                        } finally {
                            busy = false
                        }
                    }
                })
            } else {
                SecureScreen()
                Card(Modifier.semantics(mergeDescendants = true) {}) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.send_sim_ok), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(stringResource(R.string.swap_will_leave, Fmt.token(amount, give.symbol)), style = MaterialTheme.typography.bodyLarge)
                            val got = if (receive.mint == Programs.WSOL_MINT) pv.into(Programs.WSOL_MINT) else pv.into(receive.mint)
                            Text(stringResource(R.string.swap_will_arrive, Fmt.token(if (got > 0) got else out, receive.symbol)), style = MaterialTheme.typography.bodyLarge)
                            // The check runs the swap on the network a few seconds after the quote, so its figure can differ: say where each comes from.
                            if (got > 0 && kotlin.math.abs(got - out) > out * 0.001) {
                                Spacer(Modifier.height(4.dp))
                                Text(stringResource(R.string.swap_vs_quote, Fmt.token(out, receive.symbol)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                warnings.forEach { WarningBox(it) }
                PrimaryButton(
                    stringResource(R.string.swap_with_wallet), icon = Icons.Filled.SwapHoriz, busy = busy,
                    enabled = warnings.none { it.severity == Severity.STOP },
                    onClick = {
                        // The demo wallet can never sign or send: it says so where the wallet would open.
                        if (model.demo) { demoTried = true; return@PrimaryButton }
                        // Paused from the Security screen: nothing leaves, whatever the screen shows.
                        if (model.sendsPaused) return@PrimaryButton
                        // What leaves and what arrives, kept for the receipt while the wallet refreshes.
                        val gotNow = pv.into(receive.mint)
                        val arrives = if (gotNow > 0) gotNow else fromBaseUnits(o.outUnits!!, receive.decimals)
                        val receivePrice = receive.price ?: snap?.holding(receive.mint)?.priceUsd
                        fun receiptFor(sig: String) = SwapReceipt(
                            giveSymbol = give.symbol, giveImage = give.image, giveAmount = amount, giveUsd = give.priceUsd?.let { amount * it },
                            receiveMint = receive.mint, receiveSymbol = receive.symbol, receiveImage = receive.image,
                            receiveAmount = arrives, receiveUsd = receivePrice?.let { arrives * it },
                            feeLamports = pv.feeLamports, solPrice = snap?.holding(Programs.WSOL_MINT)?.priceUsd,
                            at = System.currentTimeMillis(), signature = sig,
                        )
                        scope.launch {
                            busy = true
                            error = null
                            try {
                                val signed = model.app.wallet.signOnly(sender, owner, Operations.fromBase64(o.transaction!!))
                                val r = withContext(Dispatchers.IO) { model.app.swaps.execute(Operations.base64(signed), o.requestId ?: "") }
                                if (!r.ok || r.signature == null) throw if (r.error?.contains("expired", true) == true || r.error?.contains("blockhash", true) == true) Messages.EXPIRED else Messages.PRICE_MOVED
                                receipt = receiptFor(r.signature)
                                signature = r.signature
                                confirmed = withContext(Dispatchers.IO) { model.app.operations.waitConfirmed(r.signature) }
                                model.refresh()
                                model.refreshActivity()
                            } catch (e: Throwable) {
                                error = Messages.of(e)
                                preview = null
                                order = null
                                attempt++
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
                if (demoTried) InfoLine(stringResource(R.string.demo_no_sign))
                if (busy) Text(stringResource(R.string.approve_in_wallet), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(stringResource(R.string.swap_source), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** All the tokens the wallet can give, with what each is worth. */
@Composable
private fun GivePicker(gives: List<Holding>, current: String, masked: Boolean, onPick: (String) -> Unit) {
    val x = LocalExtra.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        gives.forEach { h ->
            TokenCard(
                h.image, h.symbol, h.title(),
                if (masked) "$MASK ${h.symbol}" else Fmt.token(h.amount, h.symbol) + (h.valueUsd?.let { "  ·  ${Fmt.usd(it)}" } ?: ""),
                note = if (h.key == current) stringResource(R.string.swap_selected) to x.positive else null,
                busy = false,
            ) { onPick(h.key) }
        }
    }
}

/**
 * The token to receive: the wallet's own tokens first, then any Solana token found by search. A token Serein
 * doesn't know comes with CoinGecko's market check.
 */
@Composable
private fun TokenFinder(model: WalletModel, mine: List<Holding>, exclude: String, onPick: (Side, MarketCheck?) -> Unit) {
    var picking by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<UserMessage?>(null) }
    val scope = rememberCoroutineScope()

    // Reads the token's program and decimals if needed, and its market check if Serein doesn't know it.
    fun choose(mint: String, cached: MarketCheck?, side: suspend () -> Side?) {
        if (picking != null) return
        picking = mint
        error = null
        scope.launch {
            try {
                val s = side()
                if (s == null) {
                    error = UserMessage(R.string.swap_not_token, R.string.swap_not_token_do)
                    return@launch
                }
                val check = if (mint in TokenSafety.KNOWN) null else cached ?: runCatching {
                    if (model.demo) Demo.check(mint) else withContext(Dispatchers.IO) { model.app.market.check(mint) }
                }.getOrNull()
                onPick(s, check)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = Messages.of(e)
            } finally {
                picking = null
            }
        }
    }

    TokenSearch(
        model, mine, exclude = exclude, picking = picking, pickError = error, onType = { error = null },
        onMine = { h -> choose(h.mint, h.check) { h.side() } },
        onFound = { t ->
            choose(t.mint, null) {
                val held = model.snapshot?.holding(t.mint)
                val info = when {
                    held != null -> (held.tokenProgram ?: Programs.TOKEN.base58()) to held.decimals
                    model.demo -> Programs.TOKEN.base58() to 6
                    else -> withContext(Dispatchers.IO) { model.app.rpc.mintInfo(t.mint) }
                }
                info?.let { (program, decimals) ->
                    Side(t.mint, (t.symbol ?: Fmt.short(t.mint)).take(12), decimals, t.priceUsd, program, t.image, t.name)
                }
            }
        },
    )
}

/** The figures that matter before buying a token Serein doesn't know, from CoinGecko Onchain. */
@Composable
internal fun CheckSummary(c: MarketCheck) {
    Card(Modifier.semantics(mergeDescendants = true) {}) {
        Text(
            (stringResource(R.string.mc_title) + " · " + stringResource(R.string.mc_source)).uppercase(),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        if (!c.listed) {
            Text(stringResource(R.string.mc_not_listed_line), style = MaterialTheme.typography.bodyLarge)
            return@Card
        }
        c.gtScore?.let { Fact(stringResource(R.string.mc_score), "${it.toInt()}/100") }
        c.liquidityUsd?.let { Fact(stringResource(R.string.mc_liquidity), Fmt.usdShort(it)) }
        c.volume24hUsd?.let { Fact(stringResource(R.string.mc_volume), Fmt.usdShort(it)) }
        c.traders24h?.let { Fact(stringResource(R.string.mc_traders), Fmt.count(it)) }
        c.holders?.let { Fact(stringResource(R.string.mc_holders), Fmt.count(it)) }
        c.firstTradedAt?.let { Fact(stringResource(R.string.mc_first_trade), firstTradeText(it)) }
    }
}
