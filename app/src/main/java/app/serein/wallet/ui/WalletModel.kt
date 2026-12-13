package app.serein.wallet.ui

import app.serein.wallet.core.PoolWatchState
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.annotation.StringRes
import app.serein.wallet.BuildConfig
import app.serein.wallet.R
import app.serein.wallet.core.Txt
import app.serein.wallet.SereinApp
import app.serein.wallet.core.ActivityLine
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Goal
import app.serein.wallet.core.Messages
import app.serein.wallet.core.mergeOlder
import app.serein.wallet.core.UserMessage
import app.serein.wallet.data.Contact
import app.serein.wallet.data.PriceAlert
import app.serein.wallet.data.hasWaiting
import app.serein.wallet.data.Snapshot
import app.serein.wallet.demo.Demo
import app.serein.wallet.widget.BalanceWidget
import app.serein.wallet.work.Scheduler
import androidx.activity.ComponentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class Tab(@StringRes val label: Int) {
    HOME(R.string.tab_home), ASSETS(R.string.tab_assets), ACTIVITY(R.string.tab_activity), ALERTS(R.string.tab_alerts), SECURITY(R.string.tab_security),
}

sealed interface Route {
    /**
     * [to]: a contact's address, from "Send quickly to…": the flow opens on the amount.
     * [tokenKey]: the token chosen beforehand, from its page in Assets.
     */
    data class Send(val to: String? = null, val tokenKey: String? = null) : Route
    data object Receive : Route
    /** [mint]: the token of a reached alert, given if held, otherwise to pick on the receive side. */
    data class Swap(val mint: String? = null) : Route
    data object Backup : Route
    data object Licences : Route
    /** "Check a token before buying": name, address or QR code. */
    data object Check : Route
    /** "Check a link or a QR code received". */
    data object LinkCheck : Route
    data class Token(val key: String) : Route
    data class Tx(val signature: String) : Route
}

/** The app's state, shared by every screen. Reads go to the network on a background thread; nothing blocks the screen. */
class WalletModel(application: Application) : AndroidViewModel(application) {
    val app = application as SereinApp
    val store = app.store

    var onboarded by mutableStateOf(store.onboarded)
    var owner by mutableStateOf(store.owner)
    var snapshot by mutableStateOf(store.snapshot)
    var loading by mutableStateOf(false)
    var loadError by mutableStateOf<UserMessage?>(null)
    var activity by mutableStateOf(store.activity)
    var activityLoading by mutableStateOf(false)
    var activityError by mutableStateOf<UserMessage?>(null)
    /** Whether older transactions may exist past the last one listed, and where the next older page starts. */
    var activityMore by mutableStateOf(true)
    var olderLoading by mutableStateOf(false)
    var olderError by mutableStateOf<UserMessage?>(null)
    private var activityCursor: String? = store.activity.lastOrNull()?.signature
    var streak by mutableStateOf(store.streak)
    var goal by mutableStateOf(store.goal)
    var alerts by mutableStateOf(store.alerts)
    var contacts by mutableStateOf(store.contacts)
    var reported by mutableStateOf(store.reported)
    var lockEnabled by mutableStateOf(store.lockEnabled)
    var dailyLimit by mutableStateOf(store.dailyLimitUsd)
    var reminderEnabled by mutableStateOf(store.reminderEnabled)
    var reminderMinutes by mutableStateOf(store.reminderMinutes)
    var poolWatchEnabled by mutableStateOf(store.poolWatchEnabled)
    var backupDone by mutableStateOf(store.backupDone)
    var hideWidget by mutableStateOf(store.hideWidgetAmount)
    var hideAmounts by mutableStateOf(store.hideAmounts)
    var streetMode by mutableStateOf(store.streetMode)
    var sendsPaused by mutableStateOf(store.sendsPaused)
    var walletName by mutableStateOf(store.walletName)

    /** Amounts shown as dots: the eye on Home, or street mode. */
    val masked: Boolean get() = hideAmounts || streetMode

    /** The daily limit that applies now: street mode brings it down to [STREET_LIMIT_USD]. */
    val effectiveLimit: Double? get() = if (streetMode) minOf(dailyLimit ?: STREET_LIMIT_USD, STREET_LIMIT_USD) else dailyLimit

    /** The made-up demo wallet is open (demo/Demo.kt): kept in memory only, nothing saved, nothing can be signed. */
    var demo by mutableStateOf(false)
        private set

    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Route>()

    fun open(r: Route) = stack.add(r)
    fun back(): Boolean = if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); true } else false

    val today: Long get() = LocalDate.now().toEpochDay()

    init {
        // Reuses the wallet authorization saved by Seeker Connect, so signing doesn't ask to connect again.
        viewModelScope.launch { app.wallet.restore() }
        // `-Pserein.demo=true` debug builds open straight on the demo wallet, for the store screenshots.
        if (BuildConfig.DEMO) startDemo()
    }

    /** Opens the demo wallet (one tap from the first screen), so anyone can try Serein without funds. */
    fun startDemo() {
        demo = true
        onboarded = true
        owner = Demo.OWNER
        walletName = app.getString(R.string.demo_wallet_name)
        snapshot = Demo.snapshot()
        activity = Demo.activity()
        activityMore = false
        olderError = null
        contacts = Demo.contacts
        alerts = Demo.alerts
        reported = emptySet()
        streak = Demo.streak(today)
        goal = Demo.goal
        lockEnabled = true
        dailyLimit = 500.0
        backupDone = true
        hideAmounts = false
        streetMode = false
        sendsPaused = false
        loadError = null
        activityError = null
        stack.clear()
        tab = Tab.HOME
    }

    /** Leaves the demo: everything goes back to what is saved on the phone, untouched by the demo. */
    fun exitDemo() {
        demo = false
        onboarded = store.onboarded
        owner = store.owner
        walletName = store.walletName
        snapshot = store.snapshot
        activity = store.activity
        activityMore = true
        activityCursor = activity.lastOrNull()?.signature
        olderError = null
        contacts = store.contacts
        alerts = store.alerts
        reported = store.reported
        streak = store.streak
        goal = store.goal
        lockEnabled = store.lockEnabled
        dailyLimit = store.dailyLimitUsd
        backupDone = store.backupDone
        hideAmounts = store.hideAmounts
        streetMode = store.streetMode
        sendsPaused = store.sendsPaused
        loadError = null
        activityError = null
        stack.clear()
        tab = Tab.HOME
        if (onboarded) {
            refresh()
            refreshActivity()
        }
    }

    fun visit() {
        if (demo) return
        streak = store.streak.visit(today).also { store.streak = it }
    }

    fun refresh() {
        if (demo) { snapshot = Demo.snapshot(); return }
        val o = owner ?: return
        if (loading) return
        viewModelScope.launch {
            loading = true
            try {
                val s = withContext(Dispatchers.IO) { app.loader.load(o, store.reported, store.snapshot) }
                snapshot = s
                store.snapshot = s
                loadError = null
                BalanceWidget.refresh(app)
            } catch (e: Throwable) {
                loadError = Messages.of(e)
            } finally {
                loading = false
            }
        }
    }

    fun refreshActivity() {
        if (demo) { activity = Demo.activity(); activityMore = false; return }
        val o = owner ?: return
        if (activityLoading || olderLoading) return
        viewModelScope.launch {
            activityLoading = true
            try {
                val names = store.knownNames()
                val page = withContext(Dispatchers.IO) { app.loader.activityPage(o, snapshot, nameOf = { names[it] ?: Fmt.short(it) }) }
                activity = page.lines
                store.activity = page.lines
                activityCursor = page.last
                activityMore = page.more
                activityError = null
                olderError = null
            } catch (e: Throwable) {
                activityError = Messages.of(e)
            } finally {
                activityLoading = false
            }
        }
    }

    /** Adds the next older transactions under the list. Only the newest page is kept on the phone. */
    fun loadOlderActivity() {
        if (demo || !activityMore) return
        val o = owner ?: return
        val from = activityCursor ?: return
        if (activityLoading || olderLoading) return
        viewModelScope.launch {
            olderLoading = true
            try {
                val names = store.knownNames()
                val page = withContext(Dispatchers.IO) {
                    app.loader.activityPage(o, snapshot, nameOf = { names[it] ?: Fmt.short(it) }, before = from)
                }
                activity = mergeOlder(activity, page.lines)
                activityCursor = page.last
                activityMore = page.more
                olderError = null
            } catch (e: Throwable) {
                olderError = Messages.of(e)
            } finally {
                olderLoading = false
            }
        }
    }

    suspend fun connect(host: ComponentActivity) {
        val address = app.wallet.connect(host, app.getString(R.string.signin_statement))
        if (address != store.owner) {
            store.snapshot = null
            store.activity = emptyList()
            snapshot = null
            activity = emptyList()
            activityCursor = null
            activityMore = true
        }
        store.owner = address
        owner = address
        walletName = store.walletName
        refresh()
    }

    fun finishOnboarding() {
        store.onboarded = true
        onboarded = true
        visit()
        refresh()
        refreshActivity()
    }

    suspend fun unlink() {
        if (demo) return exitDemo()
        app.wallet.disconnect()
        store.forgetWallet()
        owner = null
        snapshot = null
        activity = emptyList()
        activityCursor = null
        activityMore = true
        olderError = null
        onboarded = false
        stack.clear()
        tab = Tab.HOME
        BalanceWidget.refresh(app)
    }

    // ---------- Settings ----------

    // In the demo, settings change on screen only: nothing is written over the real wallet's settings.

    fun setLock(on: Boolean) { if (!demo) store.lockEnabled = on; lockEnabled = on }
    fun setLimit(usd: Double?) { if (!demo) store.dailyLimitUsd = usd; dailyLimit = usd }
    fun updateGoal(g: Goal?) { if (!demo) store.goal = g; goal = g }
    fun setBackupDone() { if (!demo) store.backupDone = true; backupDone = true }
    fun updateHideWidget(on: Boolean) {
        hideWidget = on
        if (demo) return
        store.hideWidgetAmount = on
        BalanceWidget.refresh(app)
    }

    fun toggleHideAmounts() {
        hideAmounts = !hideAmounts
        if (!demo) store.hideAmounts = hideAmounts
    }

    /** Street mode on or off. Turning it off is asked of the person themselves, on the Security screen. */
    fun switchStreetMode(on: Boolean) {
        streetMode = on
        if (demo) return
        store.streetMode = on
        BalanceWidget.refresh(app)
    }

    /** Sends and swaps paused or open again. Opening them again is asked of the person, on the Security screen. */
    fun switchSendsPaused(on: Boolean) {
        sendsPaused = on
        if (!demo) store.sendsPaused = on
    }

    fun setReminder(on: Boolean, minutes: Int = reminderMinutes) {
        reminderEnabled = on
        reminderMinutes = minutes
        if (demo) return
        store.reminderEnabled = on
        store.reminderMinutes = minutes
        Scheduler.daily(app)
    }

    /** Turns the watch on the money behind lesser-known tokens on or off (only on screen in the demo). */
    fun setPoolWatch(on: Boolean) {
        poolWatchEnabled = on
        if (demo) return
        store.poolWatchEnabled = on
        if (!on) store.poolWatch = PoolWatchState()
        Scheduler.poolWatch(app)
    }

    /** Applies [change] to the alerts: on screen, and (outside the demo) saved and scheduled. */
    private fun changeAlerts(change: (List<PriceAlert>) -> List<PriceAlert>) {
        if (demo) { alerts = change(alerts); return }
        alerts = change(store.alerts).also { store.alerts = it }
        Scheduler.alerts(app)
    }

    /** A coin alert when CoinGecko lists the token ([coinId]), an onchain alert by [mint] otherwise. */
    fun addAlert(coinId: String?, mint: String, symbol: String, above: Boolean, target: Double) {
        // A second tap on the same target adds nothing.
        if (alerts.hasWaiting(coinId, mint, above, target)) return
        val a = PriceAlert(System.currentTimeMillis(), coinId.orEmpty(), symbol, above, target, mint = if (coinId == null) mint else null)
        changeAlerts { it + a }
    }

    fun removeAlert(id: Long) = changeAlerts { list -> list.filterNot { it.id == id } }

    fun rearmAlert(id: Long) = changeAlerts { list -> list.map { if (it.id == id) it.copy(triggered = false) else it } }

    private fun changeContacts(change: (List<Contact>) -> List<Contact>) {
        contacts = if (demo) change(contacts) else change(store.contacts).also { store.contacts = it }
    }

    fun saveContact(name: String, address: String) {
        val clean = name.trim().take(30)
        if (clean.isEmpty()) return
        changeContacts { list -> list.filterNot { it.address == address } + Contact(clean, address) }
    }

    fun removeContact(address: String) = changeContacts { list -> list.filterNot { it.address == address } }

    fun report(mint: String, on: Boolean) {
        val base = if (demo) reported else store.reported
        reported = (if (on) base + mint else base - mint).also { if (!demo) store.reported = it }
        refresh()
    }

    /** Contacts and past recipients by address, for the screens; the demo's own in the demo. */
    fun knownNames(): Map<String, String> = if (demo) contacts.associate { it.address to it.name } else store.knownNames()

    fun sentTodayUsd(): Double = if (demo) 0.0 else store.sentTodayUsd()

    fun recordSend(to: String, usd: Double?) {
        if (demo) return
        store.pastRecipients = store.pastRecipients + to
        usd?.let { store.addSent(it) }
    }

    companion object {
        /** The daily limit in street mode. */
        const val STREET_LIMIT_USD = 50.0
    }

    /** What the Security screen and the "Today" card check. */
    data class Check(val ok: Boolean, val title: Txt, val detail: Txt)

    fun securityChecks(canLock: Boolean): List<Check> {
        val perms = snapshot?.permissions.orEmpty()
        return listOf(
            Check(
                backupDone,
                Txt(if (backupDone) R.string.chk_backup_ok else R.string.chk_backup_todo),
                Txt(if (backupDone) R.string.chk_backup_ok_do else R.string.chk_backup_todo_do),
            ),
            Check(
                lockEnabled && canLock, Txt(R.string.chk_lock),
                Txt(
                    when {
                        !canLock -> R.string.chk_lock_no_pin
                        lockEnabled -> R.string.chk_lock_on
                        else -> R.string.chk_lock_off
                    },
                ),
            ),
            Check(
                dailyLimit != null, Txt(R.string.chk_send_limit),
                dailyLimit?.let { Txt(R.string.chk_send_limit_on, Fmt.usdWhole(it)) } ?: Txt(R.string.chk_send_limit_off),
            ),
            Check(
                perms.isEmpty(), Txt(R.string.chk_perms),
                when {
                    perms.isEmpty() -> Txt(R.string.chk_perms_none)
                    perms.size == 1 -> Txt(R.string.chk_perms_one)
                    else -> Txt(R.string.chk_perms_many, perms.size)
                },
            ),
        )
    }
}
