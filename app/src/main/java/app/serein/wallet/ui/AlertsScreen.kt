package app.serein.wallet.ui

import app.serein.wallet.core.PoolWatch
import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import app.serein.wallet.core.Fmt
import app.serein.wallet.data.PriceAlert
import app.serein.wallet.work.Notifications
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Rounds a target price to something a person would say: 64.89 → 65; 0.008428 → 0.0084. Prices starting with
 * 1 or 2 keep a third digit, or +5 % and +10 % of $0.01108 would both read $0.012: 0.011634 → 0.0116.
 */
internal fun nice(v: Double): Double {
    if (v <= 0) return v
    val digits = kotlin.math.floor(kotlin.math.log10(v)).toInt()
    val kept = if (v / 10.0.pow(digits) < 3) 2 else 1
    val step = 10.0.pow(digits - kept)
    return (v / step).roundToLong() * step
}

/** The token an alert watches: any Solana token with a price, held or not. */
private data class Watched(val mint: String, val symbol: String, val coinId: String?, val price: Double, val image: String?, val name: String?)

@Composable
fun AlertsScreen(model: WalletModel, activity: FragmentActivity) {
    // The wallet's own tokens with a trusted price, shown first in the token list.
    val mine = model.snapshot?.holdings.orEmpty().filter { it.priceUsd != null && (it.counted || it.isSol) }
        .distinctBy { it.coinId ?: it.mint }
    // No token until the person picks one, among their own tokens or any token on Solana.
    var watched by remember { mutableStateOf<Watched?>(null) }
    var picking by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    // The alert waiting for the person to confirm its deletion: one touch on the bin is not enough.
    var deleting by remember { mutableStateOf<PriceAlert?>(null) }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) pending?.invoke(); pending = null }
    fun withPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Notifications.allowed(activity)) {
            pending = action
            askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else action()
    }
    fun watch(w: Watched) {
        watched = w
        custom = ""
        picking = false
    }

    // Back closes the token list before anything else.
    BackHandler(enabled = picking) { picking = false }

    ScreenColumn {
        if (picking) {
            Header(stringResource(R.string.al_pick_title), onBack = { picking = false })
            TokenSearch(
                model, mine, needsPrice = true,
                onMine = { h -> watch(Watched(h.mint, h.symbol, h.coinId, h.priceUsd!!, h.image, h.name)) },
                onFound = { t -> watch(Watched(t.mint, (t.symbol ?: Fmt.short(t.mint)).take(12), t.coinId, t.priceUsd!!, t.image, t.name)) },
            )
            return@ScreenColumn
        }
        Header(stringResource(R.string.tab_alerts))
        SectionTitle(stringResource(R.string.al_price_alerts))
        val coin = watched
        Card {
            TokenButton(coin?.symbol, coin?.name, coin?.image, stringResource(R.string.swap_choose)) { picking = true }
            if (coin != null) {
                Spacer(Modifier.height(16.dp))
                // A token in the wallet keeps the price of the last refresh; another keeps the one found by search.
                val price = model.snapshot?.holding(coin.mint)?.priceUsd ?: coin.price
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(stringResource(R.string.al_current).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FitText(Fmt.price(price), MaterialTheme.typography.displaySmall, min = 24.sp)
                    if (coin.coinId == null) Text(stringResource(R.string.al_onchain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.al_notify_if, coin.symbol).uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                listOf(listOf(1.05, 1.10), listOf(0.95, 0.90)).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { f ->
                            val above = f > 1
                            val target = nice(price * f)
                            TargetTile(above, target, Modifier.weight(1f)) { withPermission { model.addAlert(coin.coinId, coin.mint, coin.symbol, above, target) } }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = custom, onValueChange = { custom = it.take(14) }, singleLine = true, suffix = { Text("$") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = { Text(stringResource(R.string.al_custom)) },
                    shape = Shape, modifier = Modifier.fillMaxWidth(),
                )
                val v = Fmt.parseAmount(custom)
                if (v != null) {
                    Spacer(Modifier.height(10.dp))
                    val above = v > price
                    PrimaryButton(
                        stringResource(if (above) R.string.al_notify_above else R.string.al_notify_below, coin.symbol, Fmt.price(v)),
                        onClick = { withPermission { model.addAlert(coin.coinId, coin.mint, coin.symbol, above, v); custom = "" } },
                        modifier = Modifier.aboveKeyboard(custom),
                    )
                }
            }
        }

        if (coin != null) CoinGeckoCredit()
        if (model.alerts.isNotEmpty()) {
            SectionTitle(stringResource(R.string.al_mine), modifier = Modifier.padding(top = 10.dp))
            Panel {
                model.alerts.forEachIndexed { i, a ->
                    if (i > 0) PanelDivider(inset = 70.dp)
                    val x = LocalExtra.current
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
                            Icon(
                                if (a.above) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, contentDescription = null, modifier = Modifier.size(24.dp),
                                tint = if (a.triggered) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                            Text(stringResource(if (a.above) R.string.al_line_above else R.string.al_line_below, a.symbol, Fmt.price(a.targetUsd)), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(if (a.triggered) R.string.al_triggered else R.string.al_waiting), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (a.triggered) IconButton(onClick = { model.rearmAlert(a.id) }, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.Replay, stringResource(R.string.al_rearm)) }
                        IconButton(onClick = { deleting = a }, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.Delete, stringResource(R.string.al_delete)) }
                    }
                }
            }
        }

        SectionTitle(stringResource(R.string.pw_title), modifier = Modifier.padding(top = 10.dp))
        Card {
            ToggleRow(
                stringResource(R.string.pw_toggle),
                checked = model.poolWatchEnabled,
                onChange = { on -> if (on) withPermission { model.setPoolWatch(true) } else model.setPoolWatch(false) },
                detail = stringResource(R.string.pw_detail),
            )
            Spacer(Modifier.height(10.dp))
            val watched = PoolWatch.watched(model.snapshot)
                .mapNotNull { m -> model.snapshot?.holding(m)?.symbol }
            Text(
                if (watched.isEmpty()) stringResource(R.string.pw_none) else stringResource(R.string.pw_list, watched.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Alert prices and the pool watch come from CoinGecko; with a token picked, the credit is already under its price.
        if (coin == null) CoinGeckoCredit()

        SectionTitle(stringResource(R.string.al_daily), modifier = Modifier.padding(top = 10.dp))
        Card {
            ToggleRow(
                stringResource(R.string.al_daily_toggle),
                checked = model.reminderEnabled,
                onChange = { on -> if (on) withPermission { model.setReminder(true) } else model.setReminder(false) },
                detail = stringResource(R.string.al_daily_detail),
            )
            if (model.reminderEnabled) {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.al_hour).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(8, 9, 12, 18, 21).forEach { h ->
                        Choice(stringResource(R.string.hour_short, h), selected = model.reminderMinutes == h * 60, onClick = { model.setReminder(true, h * 60) })
                    }
                }
            }
        }
    }

    deleting?.let { a ->
        SereinDialog(
            title = stringResource(R.string.al_delete_q),
            onDismiss = { deleting = null },
            confirm = stringResource(R.string.al_delete_do),
            onConfirm = { model.removeAlert(a.id); deleting = null },
        ) {
            Text(stringResource(if (a.above) R.string.al_line_above else R.string.al_line_below, a.symbol, Fmt.price(a.targetUsd)), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** One ready-made target: touching it sets the alert. */
@Composable
private fun TargetTile(above: Boolean, target: Double, modifier: Modifier, onClick: () -> Unit) {
    val x = LocalExtra.current
    Column(
        modifier.clip(Shape).background(x.cardHigh)
            .clickable(onClickLabel = stringResource(R.string.al_create), onClick = onClick)
            .heightIn(min = 84.dp).padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                if (above) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp).size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (above) R.string.al_above else R.string.al_below), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        FitText(if (target >= 1) Fmt.usdWhole(target) else Fmt.price(target), MaterialTheme.typography.headlineSmall, min = 18.sp)
    }
}
