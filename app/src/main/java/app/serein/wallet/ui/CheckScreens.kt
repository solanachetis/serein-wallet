package app.serein.wallet.ui

import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.QrCodeScanner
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.serein.wallet.R
import app.serein.wallet.core.AddressCheck
import app.serein.wallet.core.AddressInput
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.MarketCheck
import app.serein.wallet.core.Messages
import app.serein.wallet.core.Severity
import app.serein.wallet.core.TokenSafety
import app.serein.wallet.core.Txt
import app.serein.wallet.core.UserMessage
import app.serein.wallet.core.Warning
import app.serein.wallet.demo.Demo
import com.solana.publickey.SolanaPublicKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The token being checked: from the wallet, from the search, or only its address (from a QR code). */
private data class Picked(val mint: String, val symbol: String?, val name: String?, val image: String?)

/** A token address in what a QR code holds: "solana:<mint>?…" or the bare address. Null if there is none. */
internal fun mintIn(text: String): String? {
    val t = text.trim().removePrefix("solana:").substringBefore('?').trim()
    if (t.length !in 32..44) return null
    return runCatching { SolanaPublicKey.from(t) }.getOrNull()?.let { t }
}

/** A green line: the check found nothing wrong. */
@Composable
internal fun OkBox(title: String, detail: String? = null) {
    val c = LocalExtra.current.positive
    Row(Modifier.fillMaxWidth().clip(Shape).background(c.copy(alpha = 0.12f)).padding(16.dp).semantics(mergeDescendants = true) {}) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = c, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            detail?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * "Check a token before buying": a name, an address or a QR code, then the market's verdict from CoinGecko
 * in plain words. Reads only: nothing is bought or signed from here.
 */
@Composable
fun CheckScreen(model: WalletModel) {
    var picked by remember { mutableStateOf<Picked?>(null) }
    var check by remember { mutableStateOf<MarketCheck?>(null) }
    var error by remember { mutableStateOf<UserMessage?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }

    fun reset() {
        picked = null
        check = null
        error = null
    }
    BackHandler(enabled = picked != null) { reset() }

    val p = picked
    val known = p != null && p.mint in TokenSafety.KNOWN
    LaunchedEffect(p?.mint, attempt) {
        if (p == null || known) return@LaunchedEffect
        check = null
        error = null
        try {
            check = if (model.demo) Demo.check(p.mint) else withContext(Dispatchers.IO) { model.app.market.check(p.mint) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Messages.of(e)
        }
    }

    ScreenColumn {
        Header(stringResource(R.string.ck_title), onBack = { if (picked != null) reset() else model.back() })
        if (p == null) {
            Text(stringResource(R.string.ck_intro), style = MaterialTheme.typography.bodyLarge)
            SecondaryButton(stringResource(R.string.ck_scan), icon = Icons.Filled.QrCodeScanner, onClick = { scanning = !scanning })
            if (scanning) QrScanner { text ->
                scanning = false
                val m = mintIn(text)
                if (m == null) error = UserMessage(R.string.ck_qr_none, R.string.ck_qr_none_do)
                else { error = null; picked = Picked(m, null, null, null) }
            }
            error?.let { ErrorBox(it) }
            TokenSearch(
                model, mine = model.snapshot?.holdings.orEmpty().filter { !it.isSol && (it.counted || it.verdict.trust == app.serein.wallet.core.TokenTrust.UNVERIFIED) },
                onType = { error = null },
                onMine = { h -> picked = Picked(h.mint, h.symbol, h.name, h.image) },
                onFound = { t -> picked = Picked(t.mint, t.symbol, t.name, t.image) },
            )
            return@ScreenColumn
        }

        val c = check
        val symbol = p.symbol ?: c?.symbol ?: TokenSafety.KNOWN[p.mint] ?: Fmt.short(p.mint)
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            TokenLogo(p.image, symbol, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(symbol, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (p.name ?: c?.name)?.takeIf { !it.equals(symbol, ignoreCase = true) }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(Fmt.short(p.mint), style = mono(MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            known -> OkBox(stringResource(R.string.ck_known), stringResource(R.string.ck_known_why))
            c == null && error != null -> ErrorBox(error!!, onRetry = { attempt++ })
            c == null -> Busy(stringResource(R.string.mc_loading))
            !c.listed -> WarningBox(Warning(Severity.STOP, Txt(R.string.mc_not_listed), Txt(R.string.mc_not_listed_why)))
            else -> {
                val warnings = TokenSafety.marketWarnings(c, wellKnown = false)
                if (warnings.isEmpty()) OkBox(stringResource(R.string.ck_clear), stringResource(R.string.ck_clear_why))
                else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { warnings.forEach { WarningBox(it) } }
                CheckSummary(c)
            }
        }
        SecondaryButton(stringResource(R.string.ck_another), icon = Icons.Filled.Search, onClick = { reset() })
        CoinGeckoCredit()
    }
}

/**
 * "Check a link or a QR code received": says whether a link is a known official site, a known trap or unknown,
 * and whether an address is one of the person's contacts or imitates one. Never opens anything.
 */
@Composable
fun LinkCheckScreen(model: WalletModel) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    ScreenColumn {
        Header(stringResource(R.string.lk_title), onBack = { model.back() })
        Text(stringResource(R.string.lk_intro), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            value = text, onValueChange = { text = it.take(500) },
            label = { Text(stringResource(R.string.lk_label)) },
            textStyle = mono(MaterialTheme.typography.bodyLarge),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            // Paste and Scan sit on the field's own line, as on the send screen.
            trailingIcon = {
                Row(Modifier.padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldAction(stringResource(R.string.paste), Icons.Filled.ContentPaste, stringResource(R.string.lk_paste_cd)) {
                        ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.let { text = it.take(500) }
                    }
                    FieldAction(stringResource(R.string.scan), Icons.Filled.QrCodeScanner, stringResource(R.string.snd_scan_cd)) { scanning = !scanning }
                }
            },
            shape = Shape, modifier = Modifier.fillMaxWidth(), minLines = 2,
        )
        if (scanning) QrScanner { scanned -> scanning = false; text = scanned.take(500) }
        val t = text.trim()
        if (t.isNotEmpty()) LinkVerdict(model, t)
        InfoLine(stringResource(R.string.lk_never_phrase))
    }
}

@Composable
private fun LinkVerdict(model: WalletModel, t: String) {
    val web = t.removePrefix("solana:")
    val hasScheme = web.contains("://")
    val bareDomain = Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?$", RegexOption.IGNORE_CASE).matches(web)
    val address = AddressInput.parse(t)
    // A Seeker ID name ("lea.skr") looks like a site but is a person's name: not a link to judge.
    val skr = !hasScheme && Regex("^[a-z0-9-]+\\.skr$", RegexOption.IGNORE_CASE).matches(web)
    when {
        skr -> InfoLine(stringResource(R.string.lk_skr, web.lowercase()))
        hasScheme || (bareDomain && address == null) -> {
            val url = if (hasScheme) web else "https://$web"
            val warning = TokenSafety.siteWarning(url)
            when {
                warning != null -> WarningBox(Warning(Severity.STOP, Txt(R.string.lk_danger), warning))
                TokenSafety.isRealSite(url) -> OkBox(stringResource(R.string.lk_real), stringResource(R.string.lk_real_why))
                else -> WarningBox(Warning(Severity.CAREFUL, Txt(R.string.lk_unknown), Txt(R.string.lk_unknown_why)))
            }
        }
        address != null -> {
            val known = model.knownNames()
            val name = known[address.address]
            val lookalike = AddressCheck.lookalike(address.address, known)
            when {
                lookalike != null -> WarningBox(Warning(Severity.STOP, Txt(R.string.chk_lookalike, lookalike.second), Txt(R.string.chk_lookalike_do)))
                name != null -> OkBox(stringResource(R.string.lk_contact, name), Fmt.short(address.address))
                else -> WarningBox(Warning(Severity.CAREFUL, Txt(R.string.lk_address), Txt(R.string.lk_address_why)))
            }
        }
        else -> InfoLine(stringResource(R.string.lk_unreadable))
    }
}
