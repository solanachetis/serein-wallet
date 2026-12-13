package app.serein.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Goal
import app.serein.wallet.security.AppLock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(model: WalletModel, activity: FragmentActivity) {
    val snap = model.snapshot
    val x = LocalExtra.current
    // Pulling the screen down reads the wallet again.
    PullToRefreshBox(isRefreshing = model.loading && snap != null, onRefresh = { model.refresh() }) {
        ScreenColumn {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Wordmark()
                Spacer(Modifier.weight(1f))
                LinkedPill()
                Spacer(Modifier.width(6.dp))
                // In street mode the amounts stay hidden: the eye can't show them, and leaves its own setting alone.
                val eyeCd = stringResource(
                    when {
                        model.streetMode -> R.string.home_street_on
                        model.hideAmounts -> R.string.home_show_amounts
                        else -> R.string.home_hide_amounts
                    },
                )
                IconButton(
                    onClick = { if (!model.streetMode) model.toggleHideAmounts() },
                    enabled = !model.streetMode,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = eyeCd },
                ) {
                    Icon(
                        if (model.masked) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = null,
                        tint = if (model.masked) x.accentText else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp),
                    )
                }
            }

            Column {
                Text(stringResource(R.string.home_your_balance).uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val total = snap?.totalUsd
                val shown = if (model.masked) MASK_USD else total?.let { Fmt.usd(it) }
                val totalCd = if (model.masked) stringResource(R.string.home_total_hidden_cd)
                else stringResource(R.string.home_total_cd, total?.let { Fmt.usd(it) } ?: stringResource(R.string.unknown_value))
                FitText(
                    shown ?: "—",
                    style = MaterialTheme.typography.displayLarge,
                    min = 44.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp).semantics { contentDescription = totalCd },
                )
                if (snap != null && !model.masked) {
                    val usd = snap.change24hUsd
                    val pct = snap.change24hPct
                    // No real move in 24 h: grey, rather than a green "+$0.00".
                    val flat = kotlin.math.abs(usd) < 0.005 || (pct != null && Fmt.isFlat(pct))
                    Text(
                        stringResource(R.string.home_24h, Fmt.usdSigned(usd) + (pct?.let { " (${Fmt.pct(it)})" } ?: "")),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = when {
                            flat -> MaterialTheme.colorScheme.onSurfaceVariant
                            usd >= 0 -> x.positive
                            else -> x.negative
                        },
                    )
                    StaleNote(snap.pricesAt, onRefresh = { model.refresh() })
                } else if (model.streetMode) {
                    Text(stringResource(R.string.home_street_on), style = MaterialTheme.typography.bodyMedium, color = x.accentText)
                }
            }
            if (model.loading && snap == null) Busy(stringResource(R.string.home_reading))
            model.loadError?.let { ErrorBox(it, onRetry = { model.refresh() }) }

            val paused = model.sendsPaused
            if (paused) PausedBanner { model.tab = Tab.SECURITY }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // While sends are paused, Send and Swap look off; their screens say why if touched.
                BigAction(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.action_send), { model.open(Route.Send()) }, Modifier.weight(1.25f), primary = !paused, muted = paused)
                BigAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_receive), { model.open(Route.Receive) }, Modifier.weight(1f))
                BigAction(Icons.Filled.SwapHoriz, stringResource(R.string.action_swap), { model.open(Route.Swap()) }, Modifier.weight(1f), muted = paused)
            }

            QuickSend(model)
            CheckTokenCard { model.open(Route.Check) }
            Board(model, activity)
            // Prices, logos and market checks come from CoinGecko: credited where the total is shown.
            CoinGeckoCredit()
        }
    }
}

/** Sends and swaps paused from Security: said calmly on Home, with the way back to open them. */
@Composable
private fun PausedBanner(onOpen: () -> Unit) {
    val x = LocalExtra.current
    Row(
        Modifier.fillMaxWidth().clip(Shape).background(x.negative.copy(alpha = 0.13f))
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Shield, contentDescription = null, tint = x.negative, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.home_paused_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.home_paused_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RowAction(stringResource(R.string.home_paused_open), todo = true, onClick = onOpen)
    }
}

/** What a hidden amount looks like, on Home and Assets. */
const val MASK_USD = "$••••"
const val MASK = "••••"

/** "Wallet linked", with a green dot: the sober badge that replaces the technical name of the link. */
@Composable
private fun LinkedPill() {
    val x = LocalExtra.current
    val cd = stringResource(R.string.home_badge_cd)
    Row(
        Modifier.clip(Shape).border(1.dp, x.line, Shape).padding(horizontal = 10.dp, vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = cd },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(x.positive))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.home_linked).uppercase(uiLocale()), style = MaterialTheme.typography.labelSmall, color = x.positive)
    }
}

/** "Send quickly to…": the saved contacts, one tap from the amount. */
@Composable
private fun QuickSend(model: WalletModel) {
    val x = LocalExtra.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.home_quick_send), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.home_quick_verified), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (model.contacts.isEmpty()) {
            // No contact yet: one compact line, so the board below stays on the first screen.
            Row(
                Modifier.fillMaxWidth().clip(Shape).background(x.card)
                    .clickable(onClickLabel = stringResource(R.string.home_quick_new_cd)) { model.open(Route.Send()) }
                    .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).border(2.dp, x.line, CircleShape).background(x.cardHigh), contentAlignment = Alignment.Center) {
                    Text("+", style = MaterialTheme.typography.titleMedium, color = x.accentText)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.home_quick_first), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.home_quick_first_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Panel {
                // The last three contacts saved, then "New" right after them: no gap in the middle.
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 6.dp)) {
                    model.contacts.asReversed().take(3).forEach { c ->
                        QuickContact(c.name.take(1).uppercase(), c.name, Fmt.short(c.address), ring = x.positive, onClick = { model.open(Route.Send(c.address)) }, cd = stringResource(R.string.home_quick_send_to, c.name))
                    }
                    QuickContact("+", stringResource(R.string.home_quick_new), stringResource(R.string.home_quick_new_sub), ring = x.line, accent = true, onClick = { model.open(Route.Send()) }, cd = stringResource(R.string.home_quick_new_cd))
                }
            }
        }
    }
}

@Composable
private fun RowScope.QuickContact(initial: String, name: String, sub: String, ring: Color, onClick: () -> Unit, cd: String, accent: Boolean = false) {
    val x = LocalExtra.current
    Column(
        Modifier.weight(1f).clip(Shape).clickable(onClickLabel = cd, onClick = onClick).padding(vertical = 6.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).border(2.dp, ring, CircleShape).background(x.cardHigh), contentAlignment = Alignment.Center) {
            Text(initial, style = MaterialTheme.typography.titleMedium, color = if (accent) x.accentText else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, style = mono(MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "Check a token before buying": opens the check by name, address or QR code. */
@Composable
private fun CheckTokenCard(onClick: () -> Unit) {
    val x = LocalExtra.current
    Row(
        Modifier.fillMaxWidth().clip(Shape).border(1.dp, MaterialTheme.colorScheme.outline, Shape).background(x.card)
            .clickable(onClickLabel = stringResource(R.string.open), onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(Shape).background(x.cardHigh), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = x.accentText, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.home_check_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.home_check_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Your board": the SOL price and the safety score, then the savings goal on one line. */
@Composable
private fun Board(model: WalletModel, activity: FragmentActivity) {
    val snap = model.snapshot
    val x = LocalExtra.current
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern(stringResource(R.string.today_date_pattern), uiLocale()))
    var editGoal by remember { mutableStateOf(false) }

    SectionTitle(stringResource(R.string.home_board), date, Modifier.padding(top = 4.dp))

    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val sol = snap?.holdings?.firstOrNull { it.isSol }
        StatTile(
            stringResource(R.string.home_sol_price), Modifier.weight(1f).fillMaxHeight(),
            onClick = sol?.let { { model.open(Route.Token(it.key)) } }, onClickLabel = stringResource(R.string.home_sol_detail),
        ) {
            FitText(sol?.priceUsd?.let { Fmt.usd(it) } ?: "—", MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp), min = 24.sp)
            Spacer(Modifier.height(4.dp))
            ChangeText(sol?.change24hPct, suffix = stringResource(R.string.in_24h), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
        }

        val checks = model.securityChecks(remember { AppLock.canLock(activity) })
        val first = checks.firstOrNull { !it.ok }
        val ok = checks.count { it.ok }
        StatTile(
            stringResource(R.string.home_security), Modifier.weight(1f).fillMaxHeight(), todo = first != null,
            onClick = { if (first != null && checks.indexOf(first) == 0) model.open(Route.Backup) else model.tab = Tab.SECURITY },
            onClickLabel = stringResource(if (first != null) R.string.home_fix_this else R.string.home_see_security),
        ) { soft ->
            Text(bigSmall("$ok", "/${checks.size}"), style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(4.dp))
            if (first != null) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(stringResource(todoText(checks.indexOf(first))).replaceFirstChar { it.titlecase(uiLocale()) }, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.padding(start = 4.dp, bottom = 1.dp).size(18.dp))
                }
            } else {
                Text(stringResource(R.string.home_all_good), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = x.positive)
            }
        }
    }

    // The savings goal, on one line: its figures follow the eye like the balance.
    val goal = model.goal
    val goalLabel = stringResource(if (goal != null) R.string.home_goal_edit else R.string.home_goal_set)
    Column(
        Modifier.fillMaxWidth().clip(Shape).background(x.card).clickable(onClickLabel = goalLabel) { editGoal = true }
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (goal != null) stringResource(R.string.home_goal_of, Fmt.usdWhole(goal.targetUsd)) else stringResource(R.string.home_goal)).uppercase(uiLocale()),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            if (goal != null && snap != null && model.masked) {
                // With amounts hidden, the progress hides too: next to the target, it would give the balance away.
                Text(MASK, style = MaterialTheme.typography.titleMedium)
            } else if (goal != null && snap != null) {
                val p = goal.progress(snap.totalUsd)
                Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.titleMedium)
                Text(
                    " · " + when {
                        p >= 1f -> stringResource(R.string.home_goal_reached)
                        else -> stringResource(R.string.home_goal_left, Fmt.usd(goal.targetUsd - snap.totalUsd))
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (goal != null) {
                // A goal is set but the balance isn't known yet (offline): no figure rather than "Set a goal".
                Text("—", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(stringResource(R.string.home_goal_add), style = MaterialTheme.typography.bodySmall, color = x.accentText)
            }
        }
        if (goal != null && snap != null && !model.masked) {
            Spacer(Modifier.height(10.dp))
            SlantBar(goal.progress(snap.totalUsd))
        }
    }

    if (editGoal) GoalDialog(model.goal, onDismiss = { editGoal = false }, onSave = { model.updateGoal(it); editGoal = false })
}

/** The short action for the first security point not done, in the order [WalletModel.securityChecks] lists them. */
@StringRes
private fun todoText(index: Int): Int = when (index) {
    0 -> R.string.todo_backup
    1 -> R.string.todo_lock
    2 -> R.string.todo_limit
    else -> R.string.todo_perms
}

/** A big figure followed by a smaller unit: "4/5", "6 days", "86%". */
@Composable
private fun bigSmall(big: String, small: String, smallColor: Color = Color.Unspecified): AnnotatedString = buildAnnotatedString {
    append(big)
    withStyle(SpanStyle(fontSize = 24.sp, color = smallColor)) { append(small.uppercase(uiLocale())) }
}

/** A figure that shrinks to stay on one line instead of being cut. */
@Composable
fun FitText(text: String, style: TextStyle, min: TextUnit, modifier: Modifier = Modifier) {
    BasicText(
        text,
        modifier = modifier,
        // A colour given in the style wins (green "Received"); otherwise the surrounding content colour.
        style = if (style.color != Color.Unspecified) style else style.copy(color = LocalContentColor.current),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = min, maxFontSize = style.fontSize, stepSize = 2.sp),
    )
}

@Composable
fun GoalDialog(goal: Goal?, onDismiss: () -> Unit, onSave: (Goal?) -> Unit) {
    var text by remember { mutableStateOf(goal?.targetUsd?.let { Fmt.plain(it) } ?: "1000") }
    SereinDialog(
        title = stringResource(R.string.goal_title),
        onDismiss = onDismiss,
        confirm = stringResource(R.string.save),
        confirmEnabled = Fmt.parseAmount(text) != null,
        onConfirm = { Fmt.parseAmount(text)?.let { onSave(Goal(it)) } },
        dismiss = stringResource(if (goal != null) R.string.goal_remove else R.string.cancel),
        onDismissButton = { if (goal != null) onSave(null) else onDismiss() },
    ) {
        Column {
            Text(stringResource(R.string.goal_question), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(12) }, singleLine = true, prefix = { Text("$") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = Shape, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
