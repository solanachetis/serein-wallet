package app.serein.wallet.ui

import app.serein.wallet.core.PoolWatch
import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.serein.wallet.data.hasWaiting
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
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
    var showCustom by remember { mutableStateOf(false) }
    var showFollowed by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    // The alert waiting for the person to confirm its deletion: one touch on the bin is not enough.
    var deleting by remember { mutableStateOf<PriceAlert?>(null) }
    // Set when the phone refuses notifications: alerts would then never reach the person.
    var notifDenied by remember { mutableStateOf(false) }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pending?.invoke() else notifDenied = true
        pending = null
    }
    // Back from the phone's settings with notifications allowed: the note goes.
    LifecycleResumeEffect(Unit) {
        if (Notifications.allowed(activity)) notifDenied = false
        onPauseOrDispose {}
    }
    fun withPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Notifications.allowed(activity)) {
            pending = action
            askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else action()
    }
    fun watch(w: Watched) {
        watched = w
        custom = ""
        showCustom = false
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
        if (notifDenied) NotificationsOff {
            runCatching {
                activity.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
            }
        }

        // 1. The watch on the money behind lesser-known tokens: Serein's own protection, first.
        val x = LocalExtra.current
        // On: a green edge and a green shield, which also show on the light theme.
        Card(Modifier.border(1.dp, if (model.poolWatchEnabled) x.positive.copy(alpha = 0.55f) else x.line, Shape)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = if (model.poolWatchEnabled) x.positive else x.accentText, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    ToggleRow(
                        stringResource(R.string.pw_toggle),
                        checked = model.poolWatchEnabled,
                        onChange = { on -> if (on) withPermission { model.setPoolWatch(true) } else model.setPoolWatch(false) },
                        detail = stringResource(R.string.pw_detail),
                    )
                }
            }
            if (model.poolWatchEnabled) {
                val followed = PoolWatch.watched(model.snapshot).mapNotNull { m -> model.snapshot?.holding(m)?.symbol }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = x.line)
                if (followed.isEmpty()) {
                    Text(stringResource(R.string.pw_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (followed.size == 1) stringResource(R.string.pw_active_one) else stringResource(R.string.pw_active_many, followed.size),
                            style = MaterialTheme.typography.bodyMedium, color = x.positive, modifier = Modifier.weight(1f),
                        )
                        RowAction(stringResource(if (showFollowed) R.string.assets_hide else R.string.assets_show), todo = false) { showFollowed = !showFollowed }
                    }
                    if (showFollowed) Text(stringResource(R.string.pw_list, followed.joinToString(", ")), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // 2. Price alerts: ready on the wallet's main token, changed in one tap.
        SectionTitle(stringResource(R.string.al_price_alerts), modifier = Modifier.padding(top = 6.dp))
        val stables = setOf("USDC", "USDT", "PYUSD", "USDS", "EURC")
        val main = mine.filter { it.symbol.uppercase() !in stables }.maxByOrNull { it.valueUsd ?: 0.0 } ?: mine.firstOrNull()
        val coin = watched ?: main?.let { Watched(it.mint, it.symbol, it.coinId, it.priceUsd!!, it.image, it.name) }
        Card {
            if (coin == null) {
                TokenButton(null, null, null, stringResource(R.string.swap_choose)) { picking = true }
            } else {
                // A token in the wallet keeps the price of the last refresh; another keeps the one found by search.
                val price = model.snapshot?.holding(coin.mint)?.priceUsd ?: coin.price
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TokenLogo(coin.image, coin.symbol, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                        Text(listOfNotNull(coin.symbol, coin.name?.takeIf { !it.equals(coin.symbol, ignoreCase = true) }).joinToString(" · "), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.al_price_now, Fmt.price(price)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RowAction(stringResource(R.string.al_change), todo = true) { picking = true }
                }
                if (coin.coinId == null) Text(stringResource(R.string.al_onchain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1.10, 0.90).forEach { f ->
                        val above = f > 1
                        val target = nice(price * f)
                        val active = model.alerts.hasWaiting(coin.coinId, coin.mint, above, target)
                        TargetTile(above, target, stringResource(if (above) R.string.al_up else R.string.al_down), active, Modifier.weight(1f)) {
                            withPermission { model.addAlert(coin.coinId, coin.mint, coin.symbol, above, target) }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (!showCustom) {
                    TextButton(onClick = { showCustom = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.al_custom_open), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = custom, onValueChange = { custom = it.take(14) }, singleLine = true, prefix = { Text("$") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = { Text(stringResource(R.string.al_custom)) },
                            shape = Shape, modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        // Closes the block without changing token.
                        IconButton(onClick = { custom = ""; showCustom = false }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.al_custom_close))
                        }
                    }
                    val v = Fmt.parseAmount(custom)
                    if (v != null) {
                        Spacer(Modifier.height(10.dp))
                        if (v <= 0 || Fmt.price(v) == Fmt.price(price)) {
                            // Today's price, or nothing: there is no way to go for the alert to wait for.
                            Text(stringResource(R.string.al_custom_same, Fmt.price(price)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val above = v > price
                            PrimaryButton(
                                stringResource(if (above) R.string.al_set_above else R.string.al_set_below, Fmt.price(v)),
                                onClick = { withPermission { model.addAlert(coin.coinId, coin.mint, coin.symbol, above, v); custom = ""; showCustom = false } },
                                modifier = Modifier.aboveKeyboard(custom),
                            )
                        }
                    }
                }
            }
        }

        // 3. The alerts set: a reached one offers the swap right there.
        if (model.alerts.isNotEmpty()) {
            SectionTitle(stringResource(R.string.al_mine), modifier = Modifier.padding(top = 6.dp))
            Panel {
                model.alerts.forEachIndexed { i, a ->
                    if (i > 0) PanelDivider(inset = 70.dp)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
                            Icon(
                                if (a.triggered) Icons.Filled.CheckCircle else if (a.above) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                                contentDescription = null, modifier = Modifier.size(24.dp),
                                tint = if (a.triggered) x.positive else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(
                                    when {
                                        a.triggered && a.above -> R.string.al_line_hit_above
                                        a.triggered -> R.string.al_line_hit_below
                                        a.above -> R.string.al_line_above
                                        else -> R.string.al_line_below
                                    },
                                    a.symbol, Fmt.price(a.targetUsd),
                                ),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val at = a.triggeredAt
                            Text(
                                when {
                                    !a.triggered -> stringResource(R.string.al_waiting)
                                    at != null -> stringResource(R.string.al_hit_ago, Fmt.ago(at).text())
                                    else -> stringResource(R.string.al_hit)
                                },
                                style = MaterialTheme.typography.bodyMedium, color = if (a.triggered) x.positive else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (a.triggered) {
                                val mint = a.mint ?: model.snapshot?.holdings?.firstOrNull { a.coinId.isNotEmpty() && it.coinId == a.coinId }?.mint
                                val swapCd = stringResource(R.string.al_swap_cd, a.symbol)
                                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.heightIn(min = 48.dp).clip(Shape).background(x.accent)
                                            .clickable(onClickLabel = swapCd) { model.open(Route.Swap(mint)) }.padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(stringResource(R.string.al_swap).uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge, color = x.onAccent)
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    IconButton(onClick = { model.rearmAlert(a.id) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Replay, stringResource(R.string.al_rearm)) }
                                }
                            }
                        }
                        IconButton(onClick = { deleting = a }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Delete, stringResource(R.string.al_delete)) }
                    }
                }
            }
        }

        // 4. The calm morning summary.
        Card {
            ToggleRow(
                stringResource(R.string.al_morning),
                checked = model.reminderEnabled,
                onChange = { on -> if (on) withPermission { model.setReminder(true) } else model.setReminder(false) },
                detail = stringResource(R.string.al_morning_detail, stringResource(R.string.hour_short, model.reminderMinutes / 60)),
            )
            if (model.reminderEnabled) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(8, 9, 12, 18, 21).forEach { h ->
                        Choice(stringResource(R.string.hour_short, h), selected = model.reminderMinutes == h * 60, onClick = { model.setReminder(true, h * 60) })
                    }
                }
            }
        }
        // Alert prices and the watch come from CoinGecko.
        CoinGeckoCredit()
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

/** One ready-made target: touching it sets the alert. Once set, it says so and a second touch adds nothing. */
@Composable
private fun TargetTile(above: Boolean, target: Double, label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val x = LocalExtra.current
    Column(
        modifier.clip(Shape).background(x.cardHigh)
            .border(if (active) 1.5.dp else 0.dp, if (active) x.positive.copy(alpha = 0.55f) else Color.Transparent, Shape)
            .clickable(enabled = !active, onClickLabel = stringResource(R.string.al_create), onClick = onClick)
            .heightIn(min = 84.dp).padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(label.uppercase(uiLocale()), style = MaterialTheme.typography.labelMedium, color = if (above) x.positive else x.negative)
        Spacer(Modifier.height(4.dp))
        FitText(if (target >= 1) Fmt.usdWhole(target) else Fmt.price(target), MaterialTheme.typography.headlineSmall, min = 18.sp)
        if (active) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.al_active).uppercase(uiLocale()), style = MaterialTheme.typography.labelMedium, color = x.positive)
            }
        }
    }
}

/** Notifications refused: alerts would stay silent, so say it once, calmly, with the way to the phone's settings. */
@Composable
private fun NotificationsOff(onOpen: () -> Unit) {
    val c = LocalExtra.current.warn
    Row(
        Modifier.fillMaxWidth().clip(Shape).background(c.copy(alpha = 0.13f)).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Filled.NotificationsOff, contentDescription = null, tint = c, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.al_notif_off_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.al_notif_off_sub), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            RowAction(stringResource(R.string.al_notif_open), todo = true, onClick = onOpen)
        }
    }
}
