package app.serein.wallet.ui

import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import app.serein.wallet.LocalWalletHost
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Instructions
import app.serein.wallet.core.Messages
import app.serein.wallet.core.UserMessage
import app.serein.wallet.data.Permission
import app.serein.wallet.data.Contact
import app.serein.wallet.security.AppLock
import com.solana.publickey.SolanaPublicKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun SecurityScreen(model: WalletModel, activity: FragmentActivity) {
    SecureScreen()
    val canLock = remember { AppLock.canLock(activity) }
    val checks = model.securityChecks(canLock)
    val sender = LocalWalletHost.current
    val scope = rememberCoroutineScope()
    var revoking by remember { mutableStateOf<Permission?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<UserMessage?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    var editLimit by remember { mutableStateOf(false) }
    var confirmUnlink by remember { mutableStateOf(false) }
    // The contact waiting for the person to confirm its removal: one touch on the bin is not enough.
    var removing by remember { mutableStateOf<Contact?>(null) }
    var showLinked by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    // The demo wallet never signs: removing a permission says so instead.
    var demoTried by remember { mutableStateOf(false) }
    val x = LocalExtra.current

    // Lifting a protection needs the person themselves, like raising the limit. A phone with no screen lock can't ask.
    fun asked(title: Int, onOk: () -> Unit) {
        if (canLock) AppLock.authenticate(activity, activity.getString(title)) { ok -> if (ok) onOk() } else onOk()
    }

    ScreenColumn {
        val okCount = checks.count { it.ok }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Header(stringResource(R.string.tab_security)) }
            val c = if (okCount == checks.size) x.positive else x.warn
            Text(
                stringResource(R.string.sec_protected, okCount, checks.size).uppercase(uiLocale()),
                style = MaterialTheme.typography.labelMedium, color = c,
                modifier = Modifier.clip(Shape).background(c.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Text(stringResource(R.string.sec_keys), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let { ErrorBox(it) }
        if (demoTried) InfoLine(stringResource(R.string.demo_no_sign))
        done?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = x.positive, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(it, style = MaterialTheme.typography.bodyLarge, color = x.positive)
            }
        }

        // 1. Street / travel mode: three protections in one switch.
        ProtectCard(
            Icons.Filled.Flight, stringResource(R.string.sec_street), stringResource(R.string.sec_street_why), model.streetMode, highlight = true,
            onChange = { on -> if (on) model.switchStreetMode(true) else asked(R.string.sec_street_off_title) { model.switchStreetMode(false) } },
        ) {
            listOf(
                stringResource(R.string.sec_street_b1, Fmt.usdWhole(WalletModel.STREET_LIMIT_USD)),
                stringResource(R.string.sec_street_b2),
                stringResource(R.string.sec_street_b3),
            ).forEach { Text("· $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        // 2. Pause sends, like freezing a bank card.
        ProtectCard(
            Icons.Filled.Pause, stringResource(R.string.sec_pause), stringResource(R.string.sec_pause_why), model.sendsPaused, danger = true,
            onChange = { on -> if (on) model.switchSendsPaused(true) else asked(R.string.sec_pause_off_title) { model.switchSendsPaused(false) } },
        )
        // 3. Check a link or a QR code before opening it.
        Panel {
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.open)) { model.open(Route.LinkCheck) }
                    .heightIn(min = 72.dp).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Link, contentDescription = null, tint = x.accentText, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.sec_link), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.sec_link_why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // 4. The rules in force.
        Panel {
            // Backup
            val backupLabel = stringResource(if (model.backupDone) R.string.sec_review else R.string.sec_verify)
            // The whole line opens it, not only the word on the right.
            CheckRow(checks[0], Modifier.clickable(onClickLabel = backupLabel) { model.open(Route.Backup) }) {
                RowAction(backupLabel, todo = !checks[0].ok) { model.open(Route.Backup) }
            }
            PanelDivider(inset = 58.dp)
            // App lock: the whole line is the switch.
            val lockOn = model.lockEnabled && canLock
            CheckRow(checks[1], Modifier.toggleable(value = lockOn, enabled = canLock, role = Role.Switch, onValueChange = { on ->
                if (on) model.setLock(true)
                // Turning protection off needs the person themselves.
                else AppLock.authenticate(activity, activity.getString(R.string.sec_lock_off_title)) { ok -> if (ok) model.setLock(false) }
            })) {
                Switch(checked = lockOn, enabled = canLock, modifier = Modifier.padding(end = 8.dp), onCheckedChange = null)
            }
            PanelDivider(inset = 58.dp)
            // Today's limit: what left today against what may leave.
            LimitRow(model) { editLimit = true }
            PanelDivider(inset = 58.dp)
            // Permissions given to apps
            CheckRow(checks[3]) {}
        }
        model.snapshot?.permissions?.forEach { p ->
            Card {
                Text(stringResource(R.string.sec_perm_line, p.symbol, if (p.unlimited) stringResource(R.string.sec_unlimited) else Fmt.token(p.amount, p.symbol)), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.sec_perm_app, Fmt.short(p.delegate)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                PrimaryButton(stringResource(R.string.sec_revoke), icon = Icons.Filled.RemoveCircleOutline, busy = busy == p.account, onClick = { revoking = p })
            }
        }

        // 5. The rest, folded: one line each.
        FoldRow(stringResource(R.string.sec_fold_linked), showLinked) { showLinked = !showLinked }
        if (showLinked) {
            Card {
                Text(model.walletName ?: stringResource(R.string.sec_wallet_default), style = MaterialTheme.typography.titleMedium)
                model.owner?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(Fmt.grouped(it), style = mono(MaterialTheme.typography.bodyMedium), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                SecondaryButton(stringResource(R.string.sec_unlink), icon = Icons.Filled.LinkOff, onClick = { confirmUnlink = true })
            }
            if (model.contacts.isNotEmpty()) {
                SectionTitle(stringResource(R.string.address_book))
                Panel {
                    model.contacts.forEachIndexed { i, c ->
                        if (i > 0) PanelDivider(inset = 70.dp)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TokenLogo(null, c.name, 40.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                                Text(c.name, style = MaterialTheme.typography.titleMedium)
                                Text(Fmt.short(c.address), style = mono(MaterialTheme.typography.bodyMedium), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { removing = c }, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.Delete, stringResource(R.string.sec_remove_contact, c.name)) }
                        }
                    }
                }
            }
            if (model.reported.isNotEmpty()) {
                SectionTitle(stringResource(R.string.sec_reported))
                Panel {
                    model.reported.forEachIndexed { i, mint ->
                        if (i > 0) PanelDivider()
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(model.snapshot?.holdings?.firstOrNull { it.mint == mint }?.symbol ?: Fmt.short(mint), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            RowAction(stringResource(R.string.sec_undo), todo = false) { model.report(mint, false) }
                        }
                    }
                }
            }
        }
        FoldRow(stringResource(R.string.sec_fold_privacy), showPrivacy) { showPrivacy = !showPrivacy }
        if (showPrivacy) {
            Card {
                Privacy(stringResource(R.string.priv_no_tracking))
                Privacy(stringResource(R.string.priv_no_personal))
                Privacy(stringResource(R.string.priv_one_server))
                Privacy(stringResource(R.string.priv_screens))
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = x.line)
                ToggleRow(stringResource(R.string.sec_hide_widget), checked = model.hideWidget, onChange = { model.updateHideWidget(it) })
            }
            Panel {
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.open)) { model.open(Route.Licences) }.heightIn(min = 56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.sec_licences), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    revoking?.let { p ->
        SereinDialog(
            title = stringResource(R.string.sec_revoke_q),
            onDismiss = { revoking = null },
            confirm = stringResource(R.string.sec_remove),
            onConfirm = {
                revoking = null
                if (model.demo) { demoTried = true; return@SereinDialog }
                scope.launch {
                    busy = p.account
                    error = null
                    done = null
                    try {
                        val owner = model.owner ?: throw Messages.UNKNOWN
                        val ix = Instructions.revoke(SolanaPublicKey.from(p.account), SolanaPublicKey.from(owner), SolanaPublicKey.from(p.tokenProgram))
                        // Checked first on the network, without sending: nothing may leave but the fee.
                        val tx = withContext(Dispatchers.IO) { model.app.operations.compile(owner, listOf(ix)) }
                        val preview = model.app.operations.preview(owner, tx)
                        preview.refusal?.let { throw it }
                        val sig = model.app.wallet.signAndSend(sender, owner) {
                            withContext(Dispatchers.IO) { model.app.operations.compile(owner, listOf(ix)) }
                        }
                        if (model.app.operations.waitConfirmed(sig)) done = activity.getString(R.string.sec_revoked) else error = Messages.NOT_CONFIRMED
                        model.refresh()
                    } catch (e: Throwable) {
                        error = Messages.of(e)
                    } finally {
                        busy = null
                    }
                }
            },
        ) {
            Text(
                stringResource(R.string.sec_revoke_body, Fmt.short(p.delegate), p.symbol),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }

    if (editLimit) LimitDialog(model.dailyLimit, onDismiss = { editLimit = false }) { v ->
        editLimit = false
        val current = model.dailyLimit
        val raising = v == null || (current != null && v > current)
        // Raising the limit (or removing it) needs the person themselves: a thief with an unlocked phone cannot.
        if (v == current) Unit
        else if (raising && canLock) AppLock.authenticate(activity, activity.getString(R.string.sec_raise_title)) { ok -> if (ok) model.setLimit(v) }
        else model.setLimit(v)
    }

    removing?.let { c ->
        SereinDialog(
            title = stringResource(R.string.sec_remove_contact_q),
            onDismiss = { removing = null },
            confirm = stringResource(R.string.sec_remove),
            onConfirm = { model.removeContact(c.address); removing = null },
        ) {
            Text(stringResource(R.string.sec_remove_contact_body, c.name), style = MaterialTheme.typography.bodyLarge)
        }
    }

    if (confirmUnlink) SereinDialog(
        title = stringResource(R.string.sec_unlink_q),
        onDismiss = { confirmUnlink = false },
        confirm = stringResource(R.string.sec_unlink_do),
        onConfirm = {
            confirmUnlink = false
            scope.launch { runCatching { model.unlink() } }
        },
    ) {
        Text(
            stringResource(R.string.sec_unlink_body),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** One line of the safety check: green when it is fine, orange when there is something to do. */
@Composable
private fun CheckRow(c: WalletModel.Check, modifier: Modifier = Modifier, action: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(modifier).heightIn(min = 76.dp).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (c.ok) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber, contentDescription = stringResource(if (c.ok) R.string.check_ok_cd else R.string.check_todo_cd),
            tint = if (c.ok) LocalExtra.current.positive else LocalExtra.current.warn, modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(c.title.text(), style = MaterialTheme.typography.titleMedium)
            Text(c.detail.text(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        action()
    }
}

@Composable
private fun Privacy(text: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Filled.Shield, contentDescription = null, tint = LocalExtra.current.positive, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun LimitDialog(current: Double?, onDismiss: () -> Unit, onSave: (Double?) -> Unit) {
    var text by remember { mutableStateOf(current?.let { Fmt.plain(it) } ?: "") }
    // "None" is one choice among the others, kept only with Save: Cancel never removes the limit.
    var none by remember { mutableStateOf(current == null) }
    SereinDialog(
        title = stringResource(R.string.limit_title),
        onDismiss = onDismiss,
        confirm = stringResource(R.string.save),
        confirmEnabled = none || Fmt.parseAmount(text) != null,
        onConfirm = { onSave(if (none) null else Fmt.parseAmount(text)) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(100, 500, 1000).forEach { v ->
                    Choice(Fmt.usdWhole(v.toDouble()), selected = !none && text == v.toString(), onClick = { text = v.toString(); none = false })
                }
                Choice(stringResource(R.string.limit_none), selected = none, onClick = { none = true; text = "" })
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(10); none = false }, singleLine = true, prefix = { Text("$") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), label = { Text(stringResource(R.string.limit_per_day)) },
                shape = Shape, modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.limit_auth), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A protection that is on or off, with what it does under it once on. */
@Composable
private fun ProtectCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    highlight: Boolean = false,
    /** An emergency stop (pause sends): calm red once on, so it never reads like street mode. */
    danger: Boolean = false,
    more: (@Composable () -> Unit)? = null,
) {
    val x = LocalExtra.current
    val on = if (danger) x.negative else x.accent
    Column(
        Modifier.fillMaxWidth().clip(Shape).background(x.card)
            .background(if (checked && danger) x.negative.copy(alpha = 0.10f) else Color.Transparent)
            .border(
                1.dp,
                when {
                    checked -> if (danger) x.negative.copy(alpha = 0.65f) else x.accent.copy(alpha = 0.9f)
                    // Off, the suggested protection keeps an edge that also shows on the light theme.
                    highlight -> MaterialTheme.colorScheme.outline
                    else -> x.line
                },
                Shape,
            )
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(Shape).background(if (checked) on else x.cardHigh), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = if (checked) (if (danger) MaterialTheme.colorScheme.onError else x.onAccent) else x.accentText, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = checked, onCheckedChange = null)
        }
        if (more != null) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = x.line)
            more()
        }
    }
}

/** Today's limit: what was sent today against what may leave, the bar, and what street mode changes. */
@Composable
private fun LimitRow(model: WalletModel, onChange: () -> Unit) {
    val x = LocalExtra.current
    val limit = model.effectiveLimit
    val sent = model.sentTodayUsd()
    // Hidden amounts (the eye, or street mode) hide what left today too.
    val m = model.masked
    val change = stringResource(R.string.sec_change)
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = change, onClick = onChange)
            .heightIn(min = 76.dp).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ok = limit != null
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber, contentDescription = stringResource(if (ok) R.string.check_ok_cd else R.string.check_todo_cd),
            tint = if (ok) x.positive else x.warn, modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (limit != null) stringResource(R.string.sec_limit_today, if (m) MASK_USD else Fmt.usd(sent), Fmt.usdWhole(limit)) else stringResource(R.string.chk_send_limit),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                when {
                    model.streetMode -> stringResource(R.string.sec_limit_street, Fmt.usdWhole(WalletModel.STREET_LIMIT_USD))
                    limit != null -> stringResource(R.string.sec_limit_left, if (m) MASK_USD else Fmt.usd((limit - sent).coerceAtLeast(0.0)))
                    else -> stringResource(R.string.chk_send_limit_off)
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (limit != null && limit > 0 && !m) {
                Spacer(Modifier.height(8.dp))
                SlantBar((sent / limit).toFloat())
            }
        }
        Spacer(Modifier.width(8.dp))
        RowAction(change, todo = limit == null, onClick = onChange)
    }
}

/** One folded line: touching it opens what is under it. */
@Composable
private fun FoldRow(title: String, open: Boolean, onClick: () -> Unit) {
    Panel {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(if (open) R.string.assets_hide else R.string.assets_show), onClick = onClick)
                .heightIn(min = 56.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(
                if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
