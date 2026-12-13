package app.serein.wallet

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.fragment.app.FragmentActivity
import app.serein.wallet.security.ScreenGuard
import app.serein.wallet.ui.Root
import app.serein.wallet.ui.SereinTheme
import app.serein.wallet.ui.WalletModel
import androidx.activity.ComponentActivity

/** The activity Seeker Connect opens the wallet app from, for approvals and signatures. */
val LocalWalletHost = staticCompositionLocalOf<ComponentActivity> { error("No wallet host") }

class MainActivity : FragmentActivity() {
    private val model: WalletModel by viewModels()

    /** English everywhere, numbers and dates included, whatever the phone's language. */
    override fun attachBaseContext(base: Context) {
        val config = Configuration(base.resources.configuration).apply { setLocale(SereinApp.LOCALE) }
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ScreenGuard.hideFromRecents(this)
        setContent {
            SereinTheme {
                CompositionLocalProvider(LocalWalletHost provides this) { Root(model, this) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (model.onboarded) {
            model.visit()
            model.refresh()
        }
    }
}
