package app.serein.wallet.ui

import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import app.serein.wallet.core.Txt
import app.serein.wallet.demo.Demo
import app.serein.wallet.core.RecipientKind
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import app.serein.wallet.LocalWalletHost
import app.serein.wallet.core.AddressCheck
import app.serein.wallet.data.SkrNames
import app.serein.wallet.core.AddressInput
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.TokenTrust
import app.serein.wallet.core.Messages
import app.serein.wallet.core.Recipient
import app.serein.wallet.core.SendChecks
import app.serein.wallet.core.SendDraft
import app.serein.wallet.core.Severity
import app.serein.wallet.core.TokenSafety
import app.serein.wallet.core.UserMessage
import app.serein.wallet.core.Warning
import app.serein.wallet.core.toBaseUnits
import app.serein.wallet.data.Holding
import app.serein.wallet.data.Operations
import app.serein.wallet.data.Preview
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

@Composable
fun SendFlow(model: WalletModel, to: String? = null) {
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
    var key by remember { mutableStateOf("sol") }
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
    var confirmed by remember { mutableStateOf<Boolean?>(null) }
    var contactName by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var demoTried by remember { mutableStateOf(false) }
    // A Seeker ID name being looked up, and whether the last one was found.
    var skrLabel by remember { mutableStateOf<String?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var nameMissing by remember { mutableStateOf(false) }

    fun back() {
        when {
            signature != null -> model.back()
            step > 1 -> { step--; error = null }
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

    val known = remember(model.contacts) { model.knownNames() }
    // Known scams and reported tokens are not offered: they would sit next to SOL and USDC as if they were money.
    val holdings = snap?.holdings.orEmpty().filter {
        it.amount > 0 && it.verdict.trust != TokenTrust.SUSPICIOUS && it.verdict.trust != TokenTrust.BLOCKED
    }
    val holding = holdings.firstOrNull { it.key == key } ?: holdings.firstOrNull()
    val price = holding?.priceUsd?.takeIf { holding.counted || holding.isSol }
    val typed = Fmt.parseAmount(amountText)
    val tokenAmount = if (inUsd && price != null) typed?.div(price) else typed
    LaunchedEffect(price == null) { if (price == null) inUsd = false }
    val solPrice = snap?.holding(app.serein.wallet.core.Programs.WSOL_MINT)?.priceUsd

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

    ScreenColumn {
        Header(stringResource(R.string.action_send), onBack = { back() })
        if (signature != null) {
            SecureScreen()
            val p = prepared!!
            Done(
                confirmed = confirmed == true,
                title = when (confirmed) {
                    true -> stringResource(R.string.send_done_ok)
                    false -> stringResource(R.string.send_done_pending)
                    null -> stringResource(R.string.send_done_going)
                },
                line = stringResource(R.string.send_done_line, Fmt.token(p.amount, p.holding.symbol), known[p.recipient.address] ?: Fmt.short(p.recipient.address)),
            )
            if (confirmed == null) Busy(stringResource(R.string.send_confirming))
            if (confirmed == false) ErrorBox(Messages.NOT_CONFIRMED)
            if (model.contacts.none { it.address == p.recipient.address } && !saved) {
                Card {
                    Text(stringResource(R.string.send_save_q), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = contactName, onValueChange = { contactName = it.take(30) }, label = { Text(stringResource(R.string.send_contact_hint)) },
                        singleLine = true, shape = Shape, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(stringResource(R.string.act_add_contact), enabled = contactName.isNotBlank(), icon = Icons.Filled.Person, onClick = {
                        model.saveContact(contactName, p.recipient.address); saved = true
                    })
                }
            }
            SecondaryButton(stringResource(R.string.act_solscan), icon = Icons.Filled.OpenInNew, onClick = { ctx.openUrl("https://solscan.io/tx/$signature") })
            PrimaryButton(stringResource(R.string.done), onClick = { model.back() })
            return@ScreenColumn
        }

        if (model.sendsPaused) {
            PausedBox(model)
            return@ScreenColumn
        }
        StepBars(step)
        error?.let { ErrorBox(it) }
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
        when (step) {
            1 -> {
                StepTitle(stringResource(R.string.send_to_who))
                OutlinedTextField(
                    value = raw,
                    onValueChange = { accept(it, fromClipboard = false) },
                    label = { Text(stringResource(R.string.send_address_label)) },
                    textStyle = mono(MaterialTheme.typography.bodyLarge),
                    // A "password" field: the keyboard neither suggests nor remembers what is typed.
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = Shape,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(stringResource(R.string.paste), icon = Icons.Filled.ContentPaste, modifier = Modifier.weight(1f), onClick = {
                        val clip = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
                        if (clip.isNullOrBlank()) error = UserMessage(R.string.send_clip_empty, R.string.send_clip_empty_do)
                        else { error = null; accept(clip, fromClipboard = true) }
                    })
                    SecondaryButton(stringResource(R.string.scan), icon = Icons.Filled.QrCodeScanner, modifier = Modifier.weight(1f), onClick = { scanning = !scanning })
                }
                if (scanning) QrScanner { text -> scanning = false; accept(text, fromClipboard = false) }
                qrWarning?.let { WarningBox(Warning(Severity.STOP, Txt(R.string.send_qr_refused), it)) }
                val r = recipient
                val name = skrLabel?.let { "$it.skr" }
                when {
                    name != null && resolving -> Busy(stringResource(R.string.send_skr_looking, name))
                    name != null && nameMissing -> ErrorBox(UserMessage(Txt(R.string.send_skr_missing, name), Txt(R.string.send_skr_missing_do)))
                    name == null && raw.isNotBlank() && r == null && qrWarning == null -> ErrorBox(Messages.INVALID_ADDRESS)
                }
                if (r != null) {
                    Card(Modifier.semantics(mergeDescendants = true) {}) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = LocalExtra.current.positive, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(known[r.address] ?: r.skrName ?: r.labelFromLink ?: stringResource(R.string.send_valid_address), style = MaterialTheme.typography.titleMedium)
                        }
                        r.skrName?.let {
                            Text(stringResource(R.string.send_skr_found, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(Fmt.grouped(r.address), style = mono(MaterialTheme.typography.bodyLarge))
                    }
                    PrimaryButton(stringResource(R.string.next), onClick = { step = 2; error = null }, modifier = Modifier.aboveKeyboard(r.address))
                }
                if (model.contacts.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.address_book), modifier = Modifier.padding(top = 10.dp))
                    model.contacts.forEach { c ->
                        Card(onClick = { accept(c.address, fromClipboard = false); step = 2 }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TokenLogo(null, c.name, size = 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(c.name, style = MaterialTheme.typography.titleMedium)
                                    Text(Fmt.short(c.address), style = mono(MaterialTheme.typography.bodyMedium), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            2 -> {
                val r = recipient ?: run { step = 1; return@ScreenColumn }
                Column {
                    StepTitle(stringResource(R.string.send_how_much))
                    Text(stringResource(R.string.send_for, known[r.address] ?: r.skrName ?: Fmt.short(r.address)), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (holdings.isEmpty()) {
                    Text(stringResource(R.string.send_empty_wallet), style = MaterialTheme.typography.bodyLarge)
                    return@ScreenColumn
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    holdings.forEach { h ->
                        Choice(h.symbol, selected = h.key == holding?.key, onClick = { key = h.key; if (h.priceUsd == null) inUsd = false })
                    }
                }
                val h = holding!!
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.take(18) },
                    label = { Text(if (inUsd) stringResource(R.string.send_amount_usd) else stringResource(R.string.send_amount_token, h.symbol)) },
                    suffix = { Text(if (inUsd) "$" else h.symbol, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    textStyle = MaterialTheme.typography.displaySmall,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = Shape,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (price != null) {
                        Choice(stringResource(R.string.in_dollars), selected = inUsd, onClick = { inUsd = true; amountText = tokenAmount?.let { Fmt.localDecimal(java.math.BigDecimal(it * price).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()) } ?: "" })
                        Choice(stringResource(R.string.in_token, h.symbol), selected = !inUsd, onClick = { inUsd = false; amountText = tokenAmount?.let { Fmt.plain(it) } ?: "" })
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        val max = if (h.isSol) (h.amount - SendChecks.SOL_RESERVE).coerceAtLeast(0.0) else h.amount
                        inUsd = false
                        amountText = Fmt.localDecimal(java.math.BigDecimal(max).setScale(h.decimals.coerceAtMost(9), java.math.RoundingMode.DOWN).stripTrailingZeros().toPlainString())
                    }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("MAX", style = MaterialTheme.typography.labelLarge, color = LocalExtra.current.accentText)
                    }
                }
                Column {
                    if (tokenAmount != null) {
                        Text(
                            if (inUsd) "≈ ${Fmt.token(tokenAmount, h.symbol)}" else price?.let { "≈ ${Fmt.usd(tokenAmount * it)}" } ?: stringResource(R.string.send_no_price),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    } else if (amountText.isNotBlank()) {
                        Text(stringResource(R.string.send_type_number), style = MaterialTheme.typography.bodyLarge, color = LocalExtra.current.negative)
                    }
                    Text(
                        stringResource(R.string.send_available, if (model.masked) "$MASK ${h.symbol}" else Fmt.token(h.amount, h.symbol) + (price?.let { " (${Fmt.usd(h.amount * it)})" } ?: "")),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                PrimaryButton(stringResource(R.string.send_check), busy = busy, enabled = tokenAmount != null, onClick = { prepare() }, modifier = Modifier.aboveKeyboard(h.key, amountText, inUsd))
                if (busy) Text(stringResource(R.string.send_checking), style = MaterialTheme.typography.bodyMedium)
                // The dollar values above come from CoinGecko prices.
                CoinGeckoCredit()
            }
            else -> ConfirmStep(
                model = model,
                p = prepared ?: run { step = 2; return@ScreenColumn },
                known = known,
                solPrice = solPrice,
                picked = picked,
                wrongPick = wrongPick,
                acknowledged = acknowledged,
                busy = busy,
                onPick = { choice ->
                    val p = prepared!!
                    if (choice == Fmt.short(p.recipient.address)) { picked = choice; wrongPick = false }
                    else { wrongPick = true; picked = null; prepared = Prepared(p.holding, p.recipient, p.amount, p.units, p.usd, p.warnings, p.preview, AddressCheck.choices(p.recipient.address)) }
                },
                onAcknowledge = { acknowledged = it },
                demoTried = demoTried,
                onSend = { send() },
                onEdit = { step = 2; demoTried = false },
            )
        }
    }
}

@Composable
private fun ConfirmStep(
    model: WalletModel,
    p: Prepared,
    known: Map<String, String>,
    solPrice: Double?,
    picked: String?,
    wrongPick: Boolean,
    acknowledged: Boolean,
    busy: Boolean,
    demoTried: Boolean,
    onPick: (String) -> Unit,
    onAcknowledge: (Boolean) -> Unit,
    onSend: () -> Unit,
    onEdit: () -> Unit,
) {
    SecureScreen()
    val x = LocalExtra.current
    val stops = p.warnings.filter { it.severity == Severity.STOP }
    val careful = p.warnings.filter { it.severity == Severity.CAREFUL }
    val name = known[p.recipient.address] ?: p.recipient.skrName
    // While the address check is open, its right answer ("ABCD…WXYZ") stays off this screen: the person
    // compares with what the recipient tells them, not with a line a few centimetres higher.
    val checking = stops.isEmpty() && picked == null
    val who = when {
        checking -> name ?: stringResource(R.string.send_to_hidden)
        name != null -> "$name (${Fmt.short(p.recipient.address)})"
        else -> Fmt.short(p.recipient.address)
    }
    val feeSol = (p.preview?.feeLamports ?: 5_000L) / 1e9
    val feeUsd = solPrice?.let { feeSol * it }
    val feeText = when {
        feeUsd == null -> Fmt.token(feeSol, "SOL")
        feeUsd < 0.01 -> stringResource(R.string.fee_under_cent)
        else -> Fmt.usd(feeUsd)
    }

    StepTitle(stringResource(R.string.send_review))
    // What leaves, to whom, for how much: read at a glance.
    Card(Modifier.semantics(mergeDescendants = true) {}) {
        Text(stringResource(R.string.send_you_send).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        FitText(p.usd?.let { Fmt.usd(it) } ?: Fmt.token(p.amount, p.holding.symbol), MaterialTheme.typography.displayMedium, min = 28.sp)
        if (p.usd != null) Text(Fmt.token(p.amount, p.holding.symbol), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = x.line)
        Fact(stringResource(R.string.send_to), who)
        Fact(stringResource(R.string.send_fee), feeText)
    }
    // The green "checked on the network" block only when nothing blocks the send: next to "Not enough
    // balance" it would say the opposite.
    p.preview?.takeIf { it.refusal == null && stops.isEmpty() }?.let { pv ->
        val solOut = pv.out(app.serein.wallet.core.Programs.WSOL_MINT)
        val extra = solOut - feeSol - (if (p.holding.isSol) p.amount else 0.0)
        Card(Modifier.semantics(mergeDescendants = true) {}) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.send_sim_ok), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.send_sim_only, Fmt.token(p.amount, p.holding.symbol)), style = MaterialTheme.typography.bodyLarge)
                    if (extra > 0.0005) Text(
                        stringResource(R.string.send_sim_rent, Fmt.token(extra, "SOL"), p.holding.symbol),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    stops.forEach { WarningBox(it) }
    careful.forEach { WarningBox(it) }

    if (stops.isEmpty()) {
        if (picked == null) {
            // The one thing left to do before sending: yellow, like every to-do in Serein.
            Column(Modifier.fillMaxWidth().clip(Shape).background(x.accent).padding(16.dp)) {
                Text(stringResource(R.string.send_confirm_address).uppercase(), style = MaterialTheme.typography.titleLarge, color = x.onAccent, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.send_confirm_how),
                    style = MaterialTheme.typography.bodyMedium, color = x.onAccent,
                )
                Spacer(Modifier.height(14.dp))
                p.choices.forEach { c ->
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(Shape).background(x.onAccent)
                            .clickable(onClickLabel = stringResource(R.string.send_pick)) { onPick(c) }.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(c, style = mono(MaterialTheme.typography.titleLarge), color = x.accent)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        } else {
            Card(Modifier.semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(stringResource(R.string.send_address_ok), style = MaterialTheme.typography.titleMedium)
                        Text(picked, style = mono(MaterialTheme.typography.titleMedium), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (wrongPick) ErrorBox(UserMessage(R.string.send_wrong_pick, R.string.send_wrong_pick_do))
        if (careful.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(Shape)
                    .toggleable(value = acknowledged, onValueChange = onAcknowledge, role = Role.Checkbox)
                    .heightIn(min = 56.dp).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = acknowledged, onCheckedChange = null, modifier = Modifier.padding(start = 2.dp, end = 14.dp))
                Text(stringResource(R.string.send_ack), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    val ready = stops.isEmpty() && picked != null && (careful.isEmpty() || acknowledged)
    PrimaryButton(stringResource(R.string.send_with_wallet), icon = Icons.Filled.ArrowUpward, enabled = ready, busy = busy, onClick = onSend)
    if (demoTried) InfoLine(stringResource(R.string.demo_no_sign))
    if (busy) Text(stringResource(R.string.approve_in_wallet), style = MaterialTheme.typography.bodyMedium)
    SecondaryButton(stringResource(R.string.send_edit_amount), onClick = onEdit, enabled = !busy)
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
