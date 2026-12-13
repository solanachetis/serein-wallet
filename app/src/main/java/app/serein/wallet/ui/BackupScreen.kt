@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.serein.wallet.ui

import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import app.serein.wallet.core.Txt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.serein.wallet.core.Severity
import app.serein.wallet.core.Warning
import java.security.SecureRandom
import java.util.Locale

private const val SEED_VAULT_WALLET = "com.solanamobile.wallet"

/**
 * Guided backup check. The secret phrase lives in the Seed Vault and Serein must never see it, so Serein
 * only picks 3 positions at random; the person compares those words between their paper and Seed Vault Wallet.
 */
@Composable
fun BackupScreen(model: WalletModel) {
    SecureScreen()
    val ctx = LocalContext.current
    val x = LocalExtra.current
    var step by remember { mutableStateOf(0) }
    var words by remember { mutableStateOf(24) }
    // A new round of the check draws 3 new positions, with every box unticked.
    var round by remember { mutableIntStateOf(0) }
    val positions = remember(words, round) { generateSequence { SecureRandom().nextInt(words) + 1 }.distinct().take(3).sorted().toList() }
    val ok = remember(words, round) { mutableStateListOf(false, false, false) }
    var mismatch by remember { mutableStateOf(false) }

    fun openSeedVault() {
        val intent = ctx.packageManager.getLaunchIntentForPackage(SEED_VAULT_WALLET)
        if (intent != null) ctx.startActivity(intent)
    }
    // On a phone without Seed Vault Wallet (another Android phone, an emulator), the button would do nothing.
    val hasSeedVault = remember { ctx.packageManager.getLaunchIntentForPackage(SEED_VAULT_WALLET) != null }

    ScreenColumn {
        Header(stringResource(R.string.bk_title), onBack = { model.back() })
        when {
            model.backupDone && step == 0 -> {
                Done(
                    confirmed = true, title = stringResource(R.string.bk_ok),
                    line = stringResource(R.string.bk_ok_line),
                )
                SecondaryButton(stringResource(R.string.bk_again), onClick = { round++; mismatch = false; step = 1 })
            }
            step == 0 -> {
                Text(stringResource(R.string.bk_why), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.bk_never_seen), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.bk_q).uppercase(uiLocale()), style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                )
                PrimaryButton(stringResource(R.string.bk_yes), onClick = { step = 1 })
                SecondaryButton(stringResource(R.string.bk_not_yet), onClick = { step = 9 })
            }
            step == 9 -> {
                StepTitle(stringResource(R.string.bk_copy_now))
                Panel {
                    stringArrayResource(R.array.bk_steps).forEachIndexed { i, t ->
                        if (i > 0) PanelDivider(inset = 70.dp)
                        NumberedStep(i + 1, t)
                    }
                }
                if (hasSeedVault) SecondaryButton(stringResource(R.string.bk_open_sv), icon = Icons.Filled.OpenInNew, onClick = { openSeedVault() }) else InfoLine(stringResource(R.string.bk_no_sv))
                PrimaryButton(stringResource(R.string.bk_done_check), onClick = { step = 1 })
                Advice()
            }
            else -> {
                StepTitle(stringResource(R.string.bk_check))
                Text(stringResource(R.string.bk_how_many), style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(12, 24).forEach { n -> Choice(stringResource(R.string.bk_words, n), selected = words == n, onClick = { words = n; mismatch = false }) }
                }
                // The thing to do right now, in the same yellow as the address check before a send.
                Column(Modifier.fillMaxWidth().clip(Shape).background(x.accent).padding(16.dp)) {
                    Text(
                        stringResource(R.string.bk_look).uppercase(uiLocale()), style = MaterialTheme.typography.titleLarge, color = x.onAccent,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        positions.forEach { Text(stringResource(R.string.bk_number, it), style = MaterialTheme.typography.displaySmall, color = x.onAccent) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.bk_compare), style = MaterialTheme.typography.bodyLarge, color = x.onAccent)
                }
                if (hasSeedVault) SecondaryButton(stringResource(R.string.bk_open_sv), icon = Icons.Filled.OpenInNew, onClick = { openSeedVault() }) else InfoLine(stringResource(R.string.bk_no_sv))
                Column {
                    positions.forEachIndexed { i, n -> TickLine(stringResource(R.string.bk_word_same, n), ok[i]) { ok[i] = it } }
                }
                if (mismatch) WarningBox(Warning(Severity.STOP, Txt(R.string.bk_mismatch), Txt(R.string.bk_mismatch_do)))
                PrimaryButton(stringResource(R.string.bk_all_same), enabled = ok.all { it }, onClick = {
                    model.setBackupDone()
                    step = 0
                })
                SecondaryButton(stringResource(R.string.bk_one_differs), onClick = { mismatch = true })
                Advice()
            }
        }
    }
}

@Composable
private fun Advice() {
    InfoLine(stringResource(R.string.bk_no_photo))
    InfoLine(stringResource(R.string.bk_never_type))
    InfoLine(stringResource(R.string.bk_nobody_asks))
}
