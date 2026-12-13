package app.serein.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.serein.wallet.R
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Messages
import app.serein.wallet.core.TokenSafety
import app.serein.wallet.core.TokenTrust
import app.serein.wallet.core.TokenWhy
import app.serein.wallet.core.UserMessage
import app.serein.wallet.data.FoundToken
import app.serein.wallet.data.Holding
import app.serein.wallet.demo.Demo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The chosen token, or an invitation to choose one. Touching it opens the token list. */
@Composable
internal fun TokenButton(symbol: String?, name: String?, image: String?, empty: String, onClick: () -> Unit) {
    val x = LocalExtra.current
    Row(
        Modifier.fillMaxWidth().clip(Shape).background(x.cardHigh)
            .clickable(onClickLabel = stringResource(R.string.swap_change_cd), onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (symbol != null) {
            TokenLogo(image, symbol, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(symbol, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (name != null && !name.equals(symbol, ignoreCase = true)) {
                    Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Icon(Icons.Filled.Search, contentDescription = null, tint = x.accentText, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(empty, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One token in a list: logo, names, a line of figures and, if any, a coloured note. */
@Composable
internal fun TokenCard(image: String?, symbol: String, title: String, line: String, note: Pair<String, Color>?, busy: Boolean, onClick: (() -> Unit)?) {
    Card(Modifier.semantics(mergeDescendants = true) {}, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TokenLogo(image, symbol, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                note?.let { Text(it.first, style = MaterialTheme.typography.labelMedium, color = it.second) }
            }
            if (busy) Text("…", style = MaterialTheme.typography.titleMedium)
        }
    }
}

internal fun Holding.title() = listOf(symbol, name).distinctBy { it.lowercase() }.joinToString(" · ")

/**
 * A search over every Solana token CoinGecko sees in a pool, with the wallet's own tokens ([mine]) shown before
 * anything is typed. Lookalikes of well-known tokens can't be picked; with [needsPrice], neither can a token
 * that has no price yet.
 */
@Composable
internal fun TokenSearch(
    model: WalletModel,
    mine: List<Holding>,
    exclude: String? = null,
    picking: String? = null,
    pickError: UserMessage? = null,
    needsPrice: Boolean = false,
    onType: () -> Unit = {},
    onMine: (Holding) -> Unit,
    onFound: (FoundToken) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<FoundToken>?>(null) }
    var searchError by remember { mutableStateOf<UserMessage?>(null) }
    val x = LocalExtra.current

    LaunchedEffect(query) {
        results = null
        if (query.trim().length < 2) return@LaunchedEffect
        delay(600)
        try {
            val found = if (model.demo) Demo.search(query) else withContext(Dispatchers.IO) { model.app.market.search(query) }
            // Well-known tokens first, then the rest as CoinGecko ranks them (most money in their pools).
            results = found.filter { it.mint != exclude }.sortedByDescending { it.mint in TokenSafety.KNOWN }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            searchError = Messages.of(e)
        }
    }
    OutlinedTextField(
        value = query, onValueChange = { query = it.take(44); searchError = null; onType() }, singleLine = true, shape = Shape,
        label = { Text(stringResource(R.string.swap_find_label)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        modifier = Modifier.fillMaxWidth(),
    )
    (pickError ?: searchError)?.let { ErrorBox(it) }
    val list = results
    if (query.trim().length < 2) {
        Text(stringResource(R.string.swap_find_any), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (mine.isNotEmpty()) {
            SectionTitle(stringResource(R.string.swap_mine))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                mine.forEach { h ->
                    TokenCard(h.image, h.symbol, h.title(), if (model.masked) "$MASK ${h.symbol}" else Fmt.token(h.amount, h.symbol), note = null, busy = picking == h.mint, onClick = if (picking != null) null else { { onMine(h) } })
                }
            }
        }
    } else when {
        list == null -> if (searchError == null) Busy(stringResource(R.string.swap_finding))
        list.isEmpty() -> Text(stringResource(R.string.swap_found_none), style = MaterialTheme.typography.bodyLarge)
        else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            list.forEach { t ->
                val v = TokenSafety.verdict(t.mint, t.symbol, t.name, t.priceUsd, t.liquidityUsd)
                val known = t.mint in TokenSafety.KNOWN
                val blocked = v.trust == TokenTrust.SUSPICIOUS || v.trust == TokenTrust.BLOCKED
                val noPrice = needsPrice && t.priceUsd == null
                val note = when {
                    known -> stringResource(R.string.swap_badge_known) to x.positive
                    v.why == TokenWhy.IMPERSONATES -> stringResource(R.string.swap_badge_imitates, v.symbol.orEmpty()) to x.negative
                    blocked -> stringResource(R.string.badge_suspicious) to x.negative
                    noPrice -> stringResource(R.string.token_no_price) to MaterialTheme.colorScheme.onSurfaceVariant
                    v.trust == TokenTrust.UNVERIFIED -> stringResource(R.string.swap_badge_thin) to x.warn
                    else -> stringResource(R.string.swap_badge_unreviewed) to MaterialTheme.colorScheme.onSurfaceVariant
                }
                TokenCard(
                    t.image, t.symbol ?: "?",
                    listOfNotNull(t.symbol, t.name).distinct().joinToString(" · "),
                    listOfNotNull(
                        t.liquidityUsd?.let { stringResource(R.string.swap_found_pools, Fmt.usdShort(it)) },
                        t.volume24hUsd?.let { stringResource(R.string.swap_found_volume, Fmt.usdShort(it)) },
                    ).joinToString("  ·  ") + "  ·  " + Fmt.short(t.mint),
                    note = note,
                    busy = picking == t.mint,
                    onClick = if (blocked || noPrice || picking != null) null else { { onFound(t) } },
                )
            }
        }
    }
    CoinGeckoCredit()
}
