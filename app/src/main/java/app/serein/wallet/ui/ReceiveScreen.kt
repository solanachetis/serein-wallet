package app.serein.wallet.ui

import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.serein.wallet.core.Fmt

@Composable
fun ReceiveScreen(model: WalletModel) {
    val ctx = LocalContext.current
    val owner = model.owner ?: return
    ScreenColumn {
        Header(stringResource(R.string.action_receive), onBack = { model.back() })
        Text(stringResource(R.string.rc_show), style = MaterialTheme.typography.bodyLarge)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { QrImage(owner) }
        Card(Modifier.semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.rc_your_address).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(Fmt.grouped(owner), style = mono(MaterialTheme.typography.titleMedium))
        }
        val clipLabel = stringResource(R.string.rc_clip_label)
        val shareTitle = stringResource(R.string.rc_share_title)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(stringResource(R.string.copy), icon = Icons.Filled.ContentCopy, modifier = Modifier.weight(1f), onClick = { copy(ctx, clipLabel, owner) })
            SecondaryButton(stringResource(R.string.share), icon = Icons.Filled.Share, modifier = Modifier.weight(1f), onClick = {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, owner), shareTitle))
            })
        }
        // The same 4 + 4 characters the sender is asked to confirm in Serein before sending.
        Card(Modifier.semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.rc_to_check).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(Fmt.short(owner), style = mono(MaterialTheme.typography.headlineSmall))
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.rc_compare),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InfoLine(stringResource(R.string.rc_solana_only))
    }
}
