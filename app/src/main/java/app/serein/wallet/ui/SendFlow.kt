package app.serein.wallet.ui

import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.serein.wallet.LocalWalletHost
import app.serein.wallet.R
import app.serein.wallet.core.AddressCheck
import app.serein.wallet.core.AddressInput
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Messages
import app.serein.wallet.core.Programs
import app.serein.wallet.core.Recipient
import app.serein.wallet.core.RecipientKind
import app.serein.wallet.core.SendChecks
import app.serein.wallet.core.SendDraft
import app.serein.wallet.core.Severity
import app.serein.wallet.core.TokenSafety
import app.serein.wallet.core.TokenTrust
import app.serein.wallet.core.Txt
import app.serein.wallet.core.UserMessage
import app.serein.wallet.core.Warning
import app.serein.wallet.core.toBaseUnits
import app.serein.wallet.data.Holding
import app.serein.wallet.data.Operations
import app.serein.wallet.data.Preview
import app.serein.wallet.data.SkrNames
import app.serein.wallet.demo.Demo
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Prepared(
    val holding: Holding,
    val recipient: Recipient,
    val amount: Double,
    val units: Long,
    val usd: Double?,
    val warnings: List<Warning>,
    val preview: Preview?,
    val choices: List<String>,
)

/** A usual send's network fee, shown before the send is simulated (the review shows the real one). */
private const val USUAL_FEE_LAMPORTS = 5_000L

/**
 * Sending, in two steps (who to, then which token and how much), a review that fits one screen, and a
 * receipt. The main button of each step stays under the thumb, above the keyboard.
 */
@Composable
fun SendFlow(model: WalletModel, to: String? = null, tokenKey: String? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sender = LocalWalletHost.current
    val snap = model.snapshot
    // From "Send quickly to…" on Home: the contact is already the recipient, the flow opens on the amount.
    val preset = remember(to) { to?.let { AddressInput.parse(it) } }
    var step by remember { mutableStateOf(if (preset != null) 2 else 1) }
    var raw by remember { mutableStateOf(if (preset != null) to.orEmpty() else "") }
    var recipient by remember { mutableStateOf(preset) }
    var clipboardChanged by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var qrWarning by remember { mutableStateOf<Txt?>(null) }
    var key by remember { mutableStateOf(tokenKey ?: "sol") }
    var pickingToken by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    // Amounts are typed in dollars by default; in the token itself when it has no reliable price.
    var inUsd by remember { mutableStateOf(true) }
    var prepared by remember { mutableStateOf<Prepared?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UserMessage?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    var wrongPick by remember { mutableStateOf(false) }
    var acknowledged by remember { mutableStateOf(false) }
    var signature by remember { mutableStateOf<String?>(null) }
    var receipt by remember { mutableStateOf<SendReceipt?>(null) }
    var confirmed by remember { mutableStateOf<Boolean?>(null) }
    var demoTried by remember { mutableStateOf(false) }
    // A Seeker ID name being looked up, and whether the last one was found.
    var skrLabel by remember { mutableStateOf<String?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var nameMissing by remember { mutableStateOf(false) }

    fun back() {
        when {
            signature != null -> model.back()
            pickingToken -> pickingToken = false
            step > 1 -> { step--; error = null; demoTried = false }
            else -> model.back()
        }
    }
    BackHandler { back() }

    fun accept(text: String, fromClipboard: Boolean) {
        qrWarning = null
        val t = text.trim()
        if (t.startsWith("http", ignoreCase = true) || t.startsWith("solana:http", ignoreCase = true)) {
            qrWarning = TokenSafety.siteWarning(t.removePrefix("solana:"))
                ?: Txt(R.string.send_qr_link)
            return
        }
        raw = t
        nameMissing = false
        skrLabel = SkrNames.label(t)
        if (skrLabel != null) {
            recipient = null
            return
        }
        recipient = AddressInput.parse(t)
        recipient?.let { r ->
            r.amountFromLink?.let { amountText = Fmt.plain(it); inUsd = false }
            r.tokenFromLink?.let { mint -> snap?.holdings?.firstOrNull { it.mint == mint && !it.isSol }?.let { key = it.key } }
        }
        if (fromClipboard) {
            // Malware that swaps copied addresses sometimes acts right after the paste: look again shortly after.
            scope.launch {
                delay(900)
                val again = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()
                if (again != null && again != t && AddressInput.parse(again) != null) clipboardChanged = true
            }
        } else clipboardChanged = false
    }

    fun paste() {
        val clip = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
        if (clip.isNullOrBlank()) error = UserMessage(R.string.send_clip_empty, R.string.send_clip_empty_do)
        else { error = null; accept(clip, fromClipboard = true) }
    }

    val known = remember(model.contacts) { model.knownNames() }
    // Known scams and reported tokens are not offered: they would sit next to SOL and USDC as if they were money.
    val held = snap?.holdings.orEmpty().filter { it.amount > 0 }
    val holdings = held.filter { it.verdict.trust != TokenTrust.SUSPICIOUS && it.verdict.trust != TokenTrust.BLOCKED }
    val hiddenSome = holdings.size < held.size
    val holding = holdings.firstOrNull { it.key == key } ?: holdings.firstOrNull()
    val price = holding?.priceUsd?.takeIf { holding.counted || holding.isSol }
    val typed = Fmt.parseAmount(amountText)
    val tokenAmount = if (inUsd && price != null) typed?.div(price) else typed
    LaunchedEffect(price == null) { if (price == null) inUsd = false }
    val solPrice = snap?.holding(Programs.WSOL_MINT)?.priceUsd

    fun prepare() {
        val r = recipient ?: return
        val h = holding ?: return
        val owner = model.owner ?: return
        val amount = tokenAmount ?: return
        scope.launch {
            busy = true
            error = null
            try {
                val units = toBaseUnits(amount, h.decimals)
                val usd = price?.let { it * amount }
                val kind = if (model.demo) RecipientKind.WALLET else withContext(Dispatchers.IO) { model.app.rpc.recipientKind(r.address) }
                val draft = SendDraft(
                    owner = owner, recipient = r, recipientKind = kind, symbol = h.symbol, isSol = h.isSol,
                    amount = amount, amountUsd = usd, tokenBalance = h.amount, solBalance = snap?.solAmount ?: 0.0,
                    walletTotalUsd = snap?.totalUsd ?: 0.0, known = known, verdict = h.verdict,
                    sentTodayUsd = model.sentTodayUsd(), dailyLimitUsd = model.effectiveLimit, clipboardChanged = clipboardChanged,
                )
                val warnings = SendChecks.run(draft).toMutableList()
                var preview: Preview? = null
                if (model.demo) {
                    preview = Demo.sendPreview(h.mint, amount)
                } else if (warnings.none { it.severity == Severity.STOP }) {
                    // Checked on the network without sending: what would really leave the wallet.
                    val ops = model.app.operations
                    val ixs = ops.sendInstructions(owner, h, r.address, units)
                    val tx = withContext(Dispatchers.IO) { ops.compile(owner, ixs) }
                    preview = withContext(Dispatchers.IO) { ops.preview(owner, tx) }
                    preview.refusal?.let { warnings.add(0, Warning(Severity.STOP, it.title, it.action)) }
                    if (preview.refusal == null && Operations.leavesMoreThanAsked(preview, h.mint, amount, h.isSol)) {
                        warnings.add(0, Warning(Severity.STOP, Txt(R.string.send_odd_check), Txt(R.string.send_odd_check_do)))
                    }
                }
                prepared = Prepared(h, r, amount, units, usd, warnings, preview, AddressCheck.choices(r.address))
                picked = null
                wrongPick = false
                acknowledged = false
                step = 3
            } catch (e: Throwable) {
                error = Messages.of(e)
            } finally {
                busy = false
            }
        }
    }

    fun send() {
        // The demo wallet can never sign or send: it says so where the wallet would open.
        if (model.demo) { demoTried = true; return }
        // Paused from the Security screen: nothing leaves, whatever the screen shows.
        if (model.sendsPaused) return
        val p = prepared ?: return
        val owner = model.owner ?: return
        scope.launch {
            busy = true
            error = null
            try {
                val ops = model.app.operations
                val ixs = ops.sendInstructions(owner, p.holding, p.recipient.address, p.units)
                val sig = model.app.wallet.signAndSend(sender, owner) { withContext(Dispatchers.IO) { ops.compile(owner, ixs) } }
                // What left and to whom, kept for the receipt while the wallet refreshes behind it.
                receipt = SendReceipt(
                    symbol = p.holding.symbol, image = p.holding.image, amount = p.amount, usd = p.usd,
                    toAddress = p.recipient.address, toName = known[p.recipient.address], toSkr = p.recipient.skrName,
                    feeLamports = p.preview?.feeLamports, solPrice = solPrice, at = System.currentTimeMillis(), signature = sig,
                )
                signature = sig
                model.recordSend(p.recipient.address, p.usd)
                confirmed = withContext(Dispatchers.IO) { ops.waitConfirmed(sig) }
                model.refresh()
                model.refreshActivity()
            } catch (e: Throwable) {
                if (signature == null) error = Messages.of(e) else confirmed = false
            } finally {
                busy = false
            }
        }
    }

    // After the send: its receipt, with the actions anchored under the thumb.
    val done = receipt
    if (signature != null && done != null) {
        SendDone(model, done, confirmed)
        return
    }

    if (model.sendsPaused) {
        ScreenColumn {
            Header(stringResource(R.string.action_send), onBack = { back() })
            PausedBox(model)
        }
        return
    }

    // A .skr name typed or scanned: looked up on Solana, a moment after the last key.
    LaunchedEffect(skrLabel) {
        val label = skrLabel ?: return@LaunchedEffect
        resolving = true
        try {
            delay(400)
            val address = if (model.demo) Demo.skrName(label) else withContext(Dispatchers.IO) {
                val rpc = model.app.rpc
                SkrNames.resolve(label, rpc::accountData, rpc::largestTokenAccount)
            }
            if (skrLabel == label) {
                if (address == null) nameMissing = true
                else recipient = Recipient(address, skrName = "$label.skr")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Messages.of(e)
        } finally {
            resolving = false
        }
    }

    if (pickingToken && holding != null) {
        ScreenColumn {
            Header(stringResource(R.string.snd_pick_token), onBack = { pickingToken = false })
            SendTokenPicker(holdings, holding.key, model.masked, hiddenSome) { h ->
                key = h.key
                if (h.priceUsd == null) inUsd = false
                amountText = ""
                pickingToken = false
            }
        }
        return
    }

    when (step) {
        1 -> DockedScreen(
            title = stringResource(R.string.action_send),
            onBack = { back() },
            dock = {
                PrimaryButton(stringResource(R.string.snd_next_token), enabled = recipient != null, onClick = { step = 2; error = null })
            },
        ) {
            StepBars(1, total = 2, name = stringResource(R.string.snd_step_recipient))
            StepTitle(stringResource(R.string.send_to_who))
            error?.let { ErrorBox(it) }
            OutlinedTextField(
                value = raw,
                onValueChange = { accept(it, fromClipboard = false) },
                label = { Text(stringResource(R.string.send_address_label)) },
                textStyle = mono(MaterialTheme.typography.bodyLarge),
                // A "password" field: the keyboard neither suggests nor remembers what is typed.
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                // Paste and Scan sit on the field's own line, so the address book stays in view.
                trailingIcon = {
                    Row(Modifier.padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FieldAction(stringResource(R.string.paste), Icons.Filled.ContentPaste, stringResource(R.string.snd_paste_cd)) { paste() }
                        FieldAction(stringResource(R.string.scan), Icons.Filled.QrCodeScanner, stringResource(R.string.snd_scan_cd)) { scanning = !scanning }
                    }
                },
                shape = Shape,
                modifier = Modifier.fillMaxWidth(),
            )
            if (scanning) QrScanner { text -> scanning = false; accept(text, fromClipboard = false) }
            qrWarning?.let { WarningBox(Warning(Severity.STOP, Txt(R.string.send_qr_refused), it)) }
            val r = recipient
            val name = skrLabel?.let { "$it.skr" }
            when {
                name != null && resolving -> Busy(stringResource(R.string.send_skr_looking, name))
                name != null && nameMissing -> ErrorBox(UserMessage(Txt(R.string.send_skr_missing, name), Txt(R.string.send_skr_missing_do)))
                name == null && raw.isNotBlank() && r == null && qrWarning == null -> ErrorBox(Messages.INVALID_ADDRESS)
            }
            if (r != null) RecipientCard(r, known[r.address] ?: r.skrName ?: r.labelFromLink)
            if (model.contacts.isNotEmpty()) {
                SectionTitle(stringResource(R.string.address_book), modifier = Modifier.padding(top = 10.dp))
                Panel {
                    model.contacts.forEachIndexed { i, c ->
                        if (i > 0) PanelDivider(inset = 66.dp)
                        ContactRow(c.name, c.address) { accept(c.address, fromClipboard = false); step = 2; error = null }
                    }
                }
            }
        }

        2 -> {
            val r = recipient ?: run { step = 1; return }
            val h = holding
            DockedScreen(
                title = stringResource(R.string.action_send),
                onBack = { back() },
                dock = {
                    // The dollar values on this step come from CoinGecko prices.
                    CoinGeckoCredit()
                    if (busy) Text(stringResource(R.string.send_checking), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    PrimaryButton(stringResource(R.string.send_check), busy = busy, enabled = h != null && tokenAmount != null, onClick = { prepare() })
                },
            ) {
                StepBars(2, total = 2, name = stringResource(R.string.snd_step_amount))
                RecipientBanner(r, known[r.address]) { step = 1; error = null }
                if (h == null) {
                    Text(stringResource(R.string.send_empty_wallet), style = MaterialTheme.typography.bodyLarge)
                    return@DockedScreen
                }
                error?.let { ErrorBox(it) }
                TokenRow(h, price, model.masked) { pickingToken = true }
                AmountScene(
                    holding = h,
                    price = price,
                    amountText = amountText,
                    inUsd = inUsd,
                    tokenAmount = tokenAmount,
                    onAmount = { amountText = it.take(18) },
                    onSwitch = {
                        val p = price ?: return@AmountScene
                        if (inUsd) {
                            inUsd = false
                            amountText = tokenAmount?.let { Fmt.plain(it) } ?: ""
                        } else {
                            inUsd = true
                            amountText = tokenAmount?.let { Fmt.localDecimal(BigDecimal(it * p).setScale(2, RoundingMode.HALF_UP).toPlainString()) } ?: ""
                        }
                    },
                    onShare = { share ->
                        // SOL keeps a little back for the network fees of later sends.
                        val base = if (h.isSol) (h.amount - SendChecks.SOL_RESERVE).coerceAtLeast(0.0) else h.amount
                        val tokens = base * share
                        if (share < 1.0 && inUsd && price != null) {
                            amountText = Fmt.localDecimal(BigDecimal(tokens * price).setScale(2, RoundingMode.DOWN).toPlainString())
                        } else {
                            // The whole balance is typed in the token itself, to the last unit, never rounded up.
                            inUsd = false
                            amountText = Fmt.localDecimal(BigDecimal(tokens).setScale(h.decimals.coerceAtMost(9), RoundingMode.DOWN).stripTrailingZeros().toPlainString())
                        }
                    },
                )
                SendFacts(model, solPrice)
            }
        }

        else -> {
            val p = prepared ?: run { step = 2; return }
            val stops = p.warnings.filter { it.severity == Severity.STOP }
            val careful = p.warnings.filter { it.severity == Severity.CAREFUL }
            val ready = stops.isEmpty() && picked != null && (careful.isEmpty() || acknowledged)
            DockedScreen(
                title = stringResource(R.string.snd_review_title),
                onBack = { back() },
                dock = {
                    if (demoTried) InfoLine(stringResource(R.string.demo_no_sign))
                    if (busy) Text(stringResource(R.string.approve_in_wallet), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    PrimaryButton(stringResource(R.string.send_with_wallet), icon = Icons.Filled.ArrowUpward, enabled = ready, busy = busy, onClick = { send() })
                    TextButton(onClick = { step = 2; demoTried = false }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.send_edit_amount).uppercase(uiLocale()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    }
                },
            ) {
                ReviewBody(
                    p = p,
                    known = known,
                    solPrice = solPrice,
                    stops = stops,
                    careful = careful,
                    picked = picked,
                    wrongPick = wrongPick,
                    acknowledged = acknowledged,
                    error = error,
                    onPick = { choice ->
                        if (choice == Fmt.short(p.recipient.address)) { picked = choice; wrongPick = false }
                        else { wrongPick = true; picked = null; prepared = Prepared(p.holding, p.recipient, p.amount, p.units, p.usd, p.warnings, p.preview, AddressCheck.choices(p.recipient.address)) }
                    },
                    onAcknowledge = { acknowledged = it },
                )
            }
        }
    }
}

/**
 * A step of the send: the title, a body that scrolls, and a dock under the thumb that stays above the
 * keyboard (the screen already shrinks by the keyboard's height).
 */
@Composable
private fun DockedScreen(
    title: String,
    onBack: () -> Unit,
    dock: @Composable ColumnScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = Gutter)) {
        Header(title, onBack = onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = body,
        )
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = dock,
        )
    }
}

/** A small action inside the address field (Paste, Scan): icon and word, 48 dp tall. */
@Composable
internal fun FieldAction(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    val x = LocalExtra.current
    Row(
        Modifier.heightIn(min = 48.dp).clip(Shape).background(x.cardHigh)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = x.accentText, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text.uppercase(uiLocale()), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** The address Serein understood, whole and grouped by 4, under the name it goes by. */
@Composable
private fun RecipientCard(r: Recipient, name: String?) {
    val x = LocalExtra.current
    Card(Modifier.semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(name ?: stringResource(R.string.send_valid_address), style = MaterialTheme.typography.titleMedium)
                r.skrName?.let {
                    Text(stringResource(R.string.send_skr_found, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            Fmt.grouped(r.address), style = mono(MaterialTheme.typography.bodyLarge),
            modifier = Modifier.fillMaxWidth().clip(Shape).background(x.cardHigh).padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** One saved address in the address book panel: the whole row picks it. */
@Composable
private fun ContactRow(name: String, address: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenLogo(null, name, size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Fmt.short(address), style = mono(MaterialTheme.typography.bodyMedium), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Who the money goes to, on top of the amount step; touching it goes back to change the recipient. */
@Composable
private fun RecipientBanner(r: Recipient, contact: String?, onChange: () -> Unit) {
    val x = LocalExtra.current
    val label = listOfNotNull(contact, r.skrName).distinct().joinToString(" · ").ifEmpty { Fmt.short(r.address) }
    Row(
        Modifier.fillMaxWidth().clip(Shape).background(x.card)
            .clickable(onClickLabel = stringResource(R.string.snd_change_cd), onClick = onChange)
            .heightIn(min = 64.dp).padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenLogo(null, contact ?: r.skrName ?: "?", size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.snd_to, label), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // The short address under a name; without a name it is already the line above.
            if (contact != null || r.skrName != null) {
                Text(Fmt.short(r.address), style = mono(MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        RowAction(stringResource(R.string.snd_change), todo = true, onClick = onChange)
    }
}

/** The token being sent, with what the wallet holds of it; touching it opens the token list. */
@Composable
private fun TokenRow(h: Holding, price: Double?, masked: Boolean, onClick: () -> Unit) {
    val x = LocalExtra.current
    Row(
        Modifier.fillMaxWidth().clip(Shape).background(x.card)
            .clickable(onClickLabel = stringResource(R.string.swap_change_cd), onClick = onClick)
            .heightIn(min = 64.dp).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenLogo(h.image, h.symbol, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(h.title(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.send_available, if (masked) "$MASK ${h.symbol}" else Fmt.token(h.amount, h.symbol) + (price?.let { " (${Fmt.usd(h.amount * it)})" } ?: "")),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.heightIn(min = 40.dp).clip(Shape).background(x.cardHigh).padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.snd_token).uppercase(uiLocale()), style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

/** Puts "$" before the typed figure, or the token after it, without them being part of what is typed. */
private class AmountUnit(private val prefix: String, private val suffix: String) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        // Nothing typed yet: the grey placeholder speaks alone, nothing is drawn over it.
        if (text.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val out = AnnotatedString(prefix) + text + AnnotatedString(suffix)
        val n = text.length
        return TransformedText(out, object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset + prefix.length
            override fun transformedToOriginal(offset: Int) = (offset - prefix.length).coerceIn(0, n)
        })
    }
}

/** The amount, big and centred, with one switch between dollars and token and four quick shares. */
@Composable
private fun AmountScene(
    holding: Holding,
    price: Double?,
    amountText: String,
    inUsd: Boolean,
    tokenAmount: Double?,
    onAmount: (String) -> Unit,
    onSwitch: () -> Unit,
    onShare: (Double) -> Unit,
) {
    val x = LocalExtra.current
    val symbol = holding.symbol
    val fieldName = if (inUsd) stringResource(R.string.send_amount_usd) else stringResource(R.string.send_amount_token, symbol)
    Card {
        Text(
            stringResource(R.string.snd_amount_title).uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        val big = MaterialTheme.typography.displayMedium.let { if (amountText.length > 9) it.copy(fontSize = 34.sp, lineHeight = 38.sp) else it }
        BasicTextField(
            value = amountText,
            onValueChange = onAmount,
            singleLine = true,
            textStyle = big.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            visualTransformation = if (inUsd) AmountUnit("$", "") else AmountUnit("", " $symbol"),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldName },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                    if (amountText.isEmpty()) {
                        Text(
                            if (inUsd) "$0" else "0 $symbol", style = big, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.height(8.dp))
        if (price != null) {
            // One switch: it shows the other unit, and a touch types the amount in it.
            val other = when {
                tokenAmount == null -> if (inUsd) stringResource(R.string.snd_type_in, symbol) else stringResource(R.string.snd_type_in_dollars)
                inUsd -> "≈ ${Fmt.token(tokenAmount, symbol)}"
                else -> "≈ ${Fmt.usd(tokenAmount * price)}"
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.heightIn(min = 48.dp).clip(Shape).background(x.cardHigh)
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.snd_switch_cd, symbol), onClick = onSwitch)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.SwapVert, contentDescription = null, tint = x.accentText, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(other, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Text(stringResource(R.string.send_no_price), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        if (tokenAmount == null && amountText.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.send_type_number), style = MaterialTheme.typography.bodyMedium, color = x.negative, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.25 to "25%", 0.5 to "50%", 0.75 to "75%", 1.0 to "MAX").forEach { (share, label) ->
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(Shape).background(x.cardHigh)
                        .clickable(role = Role.Button) { onShare(share) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 19.sp, lineHeight = 22.sp), maxLines = 1)
                }
            }
        }
    }
}

/** What else the person should know before going on: the usual fee, and what is left of today's limit. */
@Composable
private fun SendFacts(model: WalletModel, solPrice: Double?) {
    Column(Modifier.fillMaxWidth().clip(Shape).background(LocalExtra.current.card).padding(horizontal = 16.dp, vertical = 6.dp)) {
        Fact(stringResource(R.string.act_fee), feeText(USUAL_FEE_LAMPORTS, solPrice))
        model.effectiveLimit?.let { limit ->
            val left = (limit - model.sentTodayUsd()).coerceAtLeast(0.0)
            Fact(stringResource(R.string.snd_limit_left), stringResource(R.string.snd_limit_today, Fmt.usd(left)))
        }
    }
}

@Composable
private fun feeText(lamports: Long, solPrice: Double?): String {
    val sol = lamports / 1e9
    val usd = solPrice?.let { sol * it }
    return when {
        usd == null -> Fmt.token(sol, "SOL")
        usd < 0.01 -> stringResource(R.string.fee_under_cent)
        else -> Fmt.usd(usd)
    }
}

/** Every token that can be sent, richest first, with a search when the list grows long. */
@Composable
private fun SendTokenPicker(holdings: List<Holding>, current: String, masked: Boolean, hiddenSome: Boolean, onPick: (Holding) -> Unit) {
    val x = LocalExtra.current
    var query by remember { mutableStateOf("") }
    if (holdings.size > 6) {
        OutlinedTextField(
            value = query, onValueChange = { query = it.take(30) }, singleLine = true, shape = Shape,
            label = { Text(stringResource(R.string.swap_find_label)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val q = query.trim()
    val shown = holdings
        .filter { q.isEmpty() || it.symbol.contains(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true) || it.mint.contains(q, ignoreCase = true) }
        .sortedByDescending { it.valueUsd ?: -1.0 }
    Panel {
        shown.forEachIndexed { i, h ->
            if (i > 0) PanelDivider(inset = 66.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onPick(h) }
                    .padding(horizontal = 16.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TokenLogo(h.image, h.symbol, size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.title(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (masked) "$MASK ${h.symbol}" else Fmt.token(h.amount, h.symbol),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    h.valueUsd?.let { Text(if (masked) MASK_USD else Fmt.usd(it), style = MaterialTheme.typography.titleSmall) }
                    if (h.key == current) Text(stringResource(R.string.swap_selected), style = MaterialTheme.typography.labelMedium, color = x.positive)
                }
            }
        }
    }
    if (hiddenSome) InfoLine(stringResource(R.string.snd_hidden_tokens))
    CoinGeckoCredit()
}

/** The review: what leaves, the network check, the warnings, and the address to confirm, on one screen. */
@Composable
private fun ReviewBody(
    p: Prepared,
    known: Map<String, String>,
    solPrice: Double?,
    stops: List<Warning>,
    careful: List<Warning>,
    picked: String?,
    wrongPick: Boolean,
    acknowledged: Boolean,
    error: UserMessage?,
    onPick: (String) -> Unit,
    onAcknowledge: (Boolean) -> Unit,
) {
    SecureScreen()
    val x = LocalExtra.current
    val name = known[p.recipient.address] ?: p.recipient.skrName
    // While the address check is open, its right answer ("ABCD…WXYZ") stays off this screen: the person
    // compares with what the recipient tells them, not with a line a few centimetres higher.
    val checking = stops.isEmpty() && picked == null
    val who = when {
        checking -> name?.let { stringResource(R.string.snd_confirm_below, it) } ?: stringResource(R.string.send_to_hidden)
        name != null -> "$name (${Fmt.short(p.recipient.address)})"
        else -> Fmt.short(p.recipient.address)
    }
    val feeLamports = p.preview?.feeLamports ?: USUAL_FEE_LAMPORTS
    val feeSol = feeLamports / 1e9

    error?.let { ErrorBox(it) }
    // What leaves, to whom, for how much: read at a glance.
    Card(Modifier.semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.send_you_send).uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FitText(p.usd?.let { Fmt.usd(it) } ?: Fmt.token(p.amount, p.holding.symbol), MaterialTheme.typography.displaySmall, min = 26.sp)
                if (p.usd != null) Text(Fmt.token(p.amount, p.holding.symbol), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            TokenLogo(p.holding.image, p.holding.symbol, size = 44.dp)
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = x.line)
        Fact(stringResource(R.string.send_to), who)
        Fact(stringResource(R.string.act_fee), feeText(feeLamports, solPrice))
    }
    // The green "checked on the network" band only when nothing blocks the send: next to "Not enough
    // balance" it would say the opposite.
    p.preview?.takeIf { it.refusal == null && stops.isEmpty() }?.let { pv ->
        val solOut = pv.out(Programs.WSOL_MINT)
        val extra = solOut - feeSol - (if (p.holding.isSol) p.amount else 0.0)
        Row(
            Modifier.fillMaxWidth().clip(Shape).background(x.positive.copy(alpha = 0.12f))
                .border(1.dp, x.positive.copy(alpha = 0.32f), Shape).padding(14.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.Top,
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.snd_sim_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.snd_sim_only, Fmt.token(p.amount, p.holding.symbol)), style = MaterialTheme.typography.bodyMedium)
                if (extra > 0.0005) Text(
                    stringResource(R.string.send_sim_rent, Fmt.token(extra, "SOL"), p.holding.symbol),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    stops.forEach { WarningBox(it) }
    careful.forEach { WarningBox(it) }

    if (stops.isEmpty()) {
        if (picked == null) {
            // The one thing left to do before sending: yellow, like every to-do in Serein.
            Column(Modifier.fillMaxWidth().clip(Shape).background(x.accent).padding(14.dp)) {
                Text(stringResource(R.string.send_confirm_address).uppercase(uiLocale()), style = MaterialTheme.typography.titleLarge, color = x.onAccent, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.snd_confirm_how), style = MaterialTheme.typography.bodyMedium, color = x.onAccent)
                Spacer(Modifier.height(10.dp))
                p.choices.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(Shape).background(x.onAccent)
                            .clickable(onClickLabel = stringResource(R.string.send_pick)) { onPick(c) }.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c, style = mono(MaterialTheme.typography.titleMedium), color = x.accent, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = x.accent)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        } else {
            // Confirmed: the yellow block folds into a calm green band, and the send button takes the yellow.
            Row(
                Modifier.fillMaxWidth().clip(Shape).background(x.positive.copy(alpha = 0.12f)).heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.snd_address_ok, picked), style = mono(MaterialTheme.typography.titleSmall))
            }
        }
        if (wrongPick) ErrorBox(UserMessage(R.string.send_wrong_pick, R.string.send_wrong_pick_do))
        if (careful.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(Shape)
                    .toggleable(value = acknowledged, onValueChange = onAcknowledge, role = Role.Checkbox)
                    .heightIn(min = 48.dp).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = acknowledged, onCheckedChange = null, modifier = Modifier.padding(start = 2.dp, end = 12.dp))
                Text(stringResource(R.string.send_ack), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Sends and swaps are paused (Security screen): says so, and leads there to open them again. */
@Composable
fun PausedBox(model: WalletModel) {
    WarningBox(Warning(Severity.STOP, Txt(R.string.pause_on_title), Txt(R.string.pause_on_why)))
    SecondaryButton(stringResource(R.string.pause_go_security), icon = Icons.Filled.Shield, onClick = {
        model.stack.clear()
        model.tab = Tab.SECURITY
    })
}

