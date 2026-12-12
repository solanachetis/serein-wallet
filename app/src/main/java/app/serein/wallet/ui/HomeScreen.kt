package app.serein.wallet.ui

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
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SwapHoriz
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
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import app.serein.wallet.core.DailyFacts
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
    ScreenColumn {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Wordmark()
            Spacer(Modifier.weight(1f))
            val badge = stringResource(R.string.home_badge_cd)
            Tag("Seeker Connect", Modifier.semantics { contentDescription = badge })
        }

        Column {
            Tag(stringResource(R.string.home_total))
            val total = snap?.totalUsd
            val totalCd = stringResource(R.string.home_total_cd, total?.let { Fmt.usd(it) } ?: stringResource(R.string.unknown_value))
            FitText(
                total?.let { Fmt.usd(it) } ?: "—",
                style = MaterialTheme.typography.displayLarge,
                min = 44.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                    .semantics { contentDescription = totalCd },
            )
            if (snap != null) {
                val usd = snap.change24hUsd
                val pct = snap.change24hPct
                Text(
                    stringResource(R.string.home_24h, Fmt.usdSigned(usd) + (pct?.let { " (${Fmt.pct(it)})" } ?: "")),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (usd >= 0) x.positive else x.negative,
                )
                StaleNote(snap.pricesAt)
            }
        }
        if (model.loading && snap == null) Busy(stringResource(R.string.home_reading))
        model.loadError?.let { ErrorBox(it, onRetry = { model.refresh() }) }

        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigAction(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.action_send), { model.open(Route.Send) }, Modifier.weight(1.25f), primary = true)
            BigAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_receive), { model.open(Route.Receive) }, Modifier.weight(1f))
            BigAction(Icons.Filled.SwapHoriz, stringResource(R.string.action_swap), { model.open(Route.Swap) }, Modifier.weight(1f))
        }

        Today(model, activity)
        // Prices, logos and market checks come from CoinGecko: credited where the total is shown.
        CoinGeckoCredit()
    }
}

/** "Today" as four counters; the one thing worth doing today is the yellow tile. */
@Composable
private fun Today(model: WalletModel, activity: FragmentActivity) {
    val snap = model.snapshot
    val x = LocalExtra.current
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern(stringResource(R.string.today_date_pattern), uiLocale()))
    var editGoal by remember { mutableStateOf(false) }

    SectionTitle(stringResource(R.string.today), date, Modifier.padding(top = 14.dp))

    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val sol = snap?.holdings?.firstOrNull { it.isSol }
        StatTile(
            "SOL", Modifier.weight(1f).fillMaxHeight(),
            onClick = sol?.let { { model.open(Route.Token(it.key)) } }, onClickLabel = stringResource(R.string.home_sol_detail),
        ) {
            FitText(sol?.priceUsd?.let { Fmt.usd(it) } ?: "—", MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp), min = 24.sp)
            Spacer(Modifier.height(4.dp))
            ChangeText(sol?.change24hPct, suffix = stringResource(R.string.since_yesterday), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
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
                    Text(stringResource(R.string.home_todo, stringResource(todoText(checks.indexOf(first)))), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.padding(start = 4.dp, bottom = 1.dp).size(18.dp))
                }
            } else {
                Text(stringResource(R.string.home_all_good), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = x.positive)
            }
        }
    }

    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val days = model.streak.count.coerceAtLeast(1)
        StatTile(stringResource(R.string.home_streak), Modifier.weight(1f).fillMaxHeight()) { soft ->
            Text(bigSmall("$days", stringResource(if (days > 1) R.string.unit_days else R.string.unit_day), soft), style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(if (days > 1) R.string.home_streak_calm else R.string.home_hello),
                style = MaterialTheme.typography.bodyMedium, color = soft,
            )
        }

        val goal = model.goal
        StatTile(
            if (goal != null) stringResource(R.string.home_goal_of, Fmt.usdWhole(goal.targetUsd)) else stringResource(R.string.home_goal),
            Modifier.weight(1f).fillMaxHeight(),
            onClick = { editGoal = true }, onClickLabel = stringResource(if (goal != null) R.string.home_goal_edit else R.string.home_goal_set),
        ) { soft ->
            if (goal != null && snap != null) {
                val p = goal.progress(snap.totalUsd)
                Text(bigSmall("${(p * 100).toInt()}", stringResource(R.string.pct_unit), soft), style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.height(10.dp))
                SlantBar(p)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (p >= 1f) stringResource(R.string.home_goal_reached) else stringResource(R.string.home_goal_left, Fmt.usd(goal.targetUsd - snap.totalUsd)),
                    style = MaterialTheme.typography.bodySmall, color = soft,
                )
            } else {
                Text("+", style = MaterialTheme.typography.displayMedium, color = x.accentText)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.home_goal_add), style = MaterialTheme.typography.bodyMedium, color = soft)
            }
        }
    }

    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = x.accentText, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        val facts = stringArrayResource(R.array.daily_facts)
        Text(facts[DailyFacts.index(model.today, facts.size)], style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        style = style.copy(color = LocalContentColor.current),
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
                value = text, onValueChange = { text = it.take(12) }, singleLine = true, suffix = { Text("$") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = Shape, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
