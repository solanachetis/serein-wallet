package app.serein.wallet.ui

import androidx.compose.ui.res.stringResource
import app.serein.wallet.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val APACHE = "Apache License 2.0"
private const val MIT = "MIT License"
private const val OFL = "SIL Open Font License 1.1"

/** What the app is built with, from the release build's dependencies, and each one's license as its authors publish it. */
private class Part(val name: String, val author: String, val licence: String)

private val Libraries = listOf(
    Part("Android Jetpack (AndroidX): Compose, Activity, Core, Fragment, Lifecycle, WorkManager, CameraX, Biometric", "The Android Open Source Project", APACHE),
    Part("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains", APACHE),
    Part("Seeker Connect, Mobile Wallet Adapter, web3-solana", "Solana Mobile", APACHE),
    Part("multimult, kBorsh", "Funkatronics", APACHE),
    Part("salkt", "Funkatronics", MIT),
    Part("ZXing", "ZXing authors", APACHE),
    Part("zxing-cpp", "zxing-cpp authors", APACHE),
    Part("buffer", "DitchOoM", APACHE),
    Part("nv-websocket-client", "Neo Visionaries", APACHE),
    Part("JetBrains Annotations, JSpecify, AutoValue Annotations", "JetBrains, JSpecify, Google", APACHE),
)

private val Fonts = listOf(
    Part("Barlow Condensed", "The Barlow Project Authors", OFL),
    Part("Montserrat", "The Montserrat.Git Project Authors", OFL),
)

/** The full texts that must travel with the code and the fonts: Apache 2.0 once for all, then each notice with its own author. */
private val Texts = listOf(
    APACHE to "licences/apache-2.0.txt",
    "$MIT · salkt" to "licences/salkt-MIT.txt",
    "$OFL · Barlow Condensed" to "licences/barlow-condensed-OFL.txt",
    "$OFL · Montserrat" to "licences/montserrat-OFL.txt",
)

@Composable
fun LicencesScreen(model: WalletModel) {
    val context = LocalContext.current
    val texts = remember {
        Texts.map { (name, path) ->
            name to runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }.getOrDefault("")
        }
    }
    ScreenColumn {
        Header(stringResource(R.string.lic_title), onBack = { model.back() })
        Text(
            stringResource(R.string.lic_intro),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SectionTitle(stringResource(R.string.lic_libraries), modifier = Modifier.padding(top = 10.dp))
        PartList(Libraries)
        SectionTitle(stringResource(R.string.lic_fonts), modifier = Modifier.padding(top = 10.dp))
        PartList(Fonts)
        SectionTitle(stringResource(R.string.lic_texts), modifier = Modifier.padding(top = 10.dp))
        texts.forEach { (name, text) ->
            Card {
                Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                blocks(text).forEach { b ->
                    Text(
                        b.text,
                        style = if (b.heading) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = if (b.heading) 8.dp else 0.dp, bottom = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PartList(parts: List<Part>) {
    Panel {
        parts.forEachIndexed { i, p ->
            if (i > 0) PanelDivider()
            Column(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp)
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(p.name, style = MaterialTheme.typography.titleMedium)
                Text("${p.author} · ${p.licence}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private class Block(val text: String, val heading: Boolean)

/**
 * The licence file is hard-wrapped at about 70 characters, which breaks badly on a phone.
 * Rejoin each paragraph's lines (only whitespace changes, never a word) and keep the
 * all-caps section names on their own line.
 */
private fun blocks(raw: String): List<Block> {
    val out = mutableListOf<Block>()
    val para = mutableListOf<String>()
    fun flush() {
        if (para.isNotEmpty()) out += Block(para.joinToString(" "), heading = false)
        para.clear()
    }
    raw.lines().map { it.trim() }.forEach { line ->
        when {
            line.isEmpty() || line.all { it == '-' } -> flush()
            line.length < 40 && line.any { it.isLetter() } && line == line.uppercase() -> {
                flush()
                out += Block(line, heading = true)
            }
            else -> para += line
        }
    }
    flush()
    return out
}
