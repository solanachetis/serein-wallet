package app.serein.wallet

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.serein.wallet.data.Market
import app.serein.wallet.data.Operations
import app.serein.wallet.data.PortfolioLoader
import app.serein.wallet.data.Relay
import app.serein.wallet.data.Rpc
import app.serein.wallet.data.Store
import app.serein.wallet.data.Swaps
import app.serein.wallet.data.WalletLink
import app.serein.wallet.security.AppLock
import app.serein.wallet.work.Notifications

/** Holds the app's few shared objects. No analytics, no crash reporter, no ad SDK: nothing leaves but what the screens ask for. */
class SereinApp : Application() {
    val store by lazy { Store(this) }
    val relay by lazy { Relay(BuildConfig.RELAY_URL) }
    val rpc by lazy { Rpc(relay) }
    val market by lazy { Market(relay) }
    val swaps by lazy { Swaps(relay) }
    val loader by lazy { PortfolioLoader(rpc, market) }
    val operations by lazy { Operations(rpc) }
    val wallet by lazy { WalletLink(this, store) }

    override fun onCreate() {
        // Amounts and dates are formatted in English (US), like the text.
        java.util.Locale.setDefault(LOCALE)
        super.onCreate()
        Notifications.createChannels(this)
        AppLock.coldStart((store.lockEnabled || store.streetMode) && store.onboarded)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) = AppLock.wentToBackground()
            // Street mode asks at every return, not only after a minute away.
            override fun onStart(owner: LifecycleOwner) =
                AppLock.cameBack((store.lockEnabled || store.streetMode) && store.onboarded, immediate = store.streetMode)
        })
    }

    // Android puts the phone's language back as the default when it changes: set English again.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        java.util.Locale.setDefault(LOCALE)
    }

    companion object {
        val LOCALE: java.util.Locale = java.util.Locale.US
    }
}

val Context.app: SereinApp get() = applicationContext as SereinApp
