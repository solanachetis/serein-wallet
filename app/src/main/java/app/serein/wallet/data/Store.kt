package app.serein.wallet.data

import android.content.Context
import android.content.SharedPreferences
import app.serein.wallet.core.ActivityLine
import app.serein.wallet.core.Goal
import app.serein.wallet.core.Streak
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Serializable
data class Contact(val name: String, val address: String)

@Serializable
data class PriceAlert(
    val id: Long,
    /** CoinGecko coin id, for listed coins; empty for an alert by [mint]. */
    val coinId: String = "",
    val symbol: String,
    /** true: "dépasse"; false: "descend sous". */
    val above: Boolean,
    val targetUsd: Double,
    val triggered: Boolean = false,
    /** For tokens CoinGecko doesn't list as a coin: their onchain price, by mint address. */
    val mint: String? = null,
    /** When the price reached the target (epoch ms); null while waiting, or for alerts reached before this was saved. */
    val triggeredAt: Long? = null,
)

/** True when the same alert is already waiting: same coin (or same mint), same side, same price. */
fun List<PriceAlert>.hasWaiting(coinId: String?, mint: String, above: Boolean, target: Double): Boolean = any {
    !it.triggered && it.above == above && kotlin.math.abs(it.targetUsd - target) <= target * 1e-9 &&
        (if (coinId != null) it.coinId == coinId else it.coinId.isEmpty() && it.mint == mint)
}

/**
 * Everything the app remembers, in the app's private storage. No key, no secret phrase, ever:
 * those stay in the Seed Vault. The wallet's public address and the wallet app's session token are here.
 */
class Store(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("serein", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun <T> read(key: String, s: KSerializer<T>): T? =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString(s, it) }.getOrNull() }

    private fun <T> write(key: String, s: KSerializer<T>, value: T?) =
        prefs.edit().apply { if (value == null) remove(key) else putString(key, json.encodeToString(s, value)) }.apply()

    private fun bool(key: String, def: Boolean) = prefs.getBoolean(key, def)
    private fun setBool(key: String, v: Boolean) = prefs.edit().putBoolean(key, v).apply()

    var onboarded: Boolean
        get() = bool("onboarded", false)
        set(v) = setBool("onboarded", v)

    var owner: String?
        get() = prefs.getString("owner", null)
        set(v) = prefs.edit().putString("owner", v).apply()

    /** Lets the wallet app recognise Serein without asking again. It cannot sign anything by itself. */
    var authToken: String?
        get() = prefs.getString("authToken", null)
        set(v) = prefs.edit().putString("authToken", v).apply()

    var walletName: String?
        get() = prefs.getString("walletName", null)
        set(v) = prefs.edit().putString("walletName", v).apply()

    var lockEnabled: Boolean
        get() = bool("lockEnabled", true)
        set(v) = setBool("lockEnabled", v)

    /** Dollars per day; null when the person turned the limit off. */
    var dailyLimitUsd: Double?
        get() = prefs.getString("dailyLimit", "500")?.toDoubleOrNull()
        set(v) = prefs.edit().putString("dailyLimit", v?.toString() ?: "off").apply()

    fun sentTodayUsd(today: Long = LocalDate.now().toEpochDay()): Double =
        if (prefs.getLong("sentDay", -1) == today) prefs.getString("sentUsd", "0")!!.toDouble() else 0.0

    fun addSent(usd: Double, today: Long = LocalDate.now().toEpochDay()) {
        val total = sentTodayUsd(today) + usd
        prefs.edit().putLong("sentDay", today).putString("sentUsd", total.toString()).apply()
    }

    var contacts: List<Contact>
        get() = read("contacts", ListSerializer(Contact.serializer())).orEmpty()
        set(v) = write("contacts", ListSerializer(Contact.serializer()), v)

    /** Addresses the person already sent to from Serein. */
    var pastRecipients: Set<String>
        get() = read("pastRecipients", SetSerializer(String.serializer())).orEmpty()
        set(v) = write("pastRecipients", SetSerializer(String.serializer()), v)

    var alerts: List<PriceAlert>
        get() = read("alerts", ListSerializer(PriceAlert.serializer())).orEmpty()
        set(v) = write("alerts", ListSerializer(PriceAlert.serializer()), v)

    var goal: Goal?
        get() = read("goal", Goal.serializer())
        set(v) = write("goal", Goal.serializer(), v)

    var streak: Streak
        get() = read("streak", Streak.serializer()) ?: Streak()
        set(v) = write("streak", Streak.serializer(), v)

    var reminderEnabled: Boolean
        get() = bool("reminder", false)
        set(v) = setBool("reminder", v)

    /** Minutes after midnight. 9:00 by default. */
    var reminderMinutes: Int
        get() = prefs.getInt("reminderAt", 9 * 60)
        set(v) = prefs.edit().putInt("reminderAt", v).apply()

    var lastReminderDay: Long
        get() = prefs.getLong("lastReminderDay", -1)
        set(v) = prefs.edit().putLong("lastReminderDay", v).apply()

    /** Watch the money in the pools of the lesser-known tokens held, and warn when most of it leaves. */
    var poolWatchEnabled: Boolean
        get() = bool("poolWatch", false)
        set(v) = setBool("poolWatch", v)

    var poolWatch: app.serein.wallet.core.PoolWatchState
        get() = read("poolWatchState", app.serein.wallet.core.PoolWatchState.serializer()) ?: app.serein.wallet.core.PoolWatchState()
        set(v) = write("poolWatchState", app.serein.wallet.core.PoolWatchState.serializer(), v)

    var backupDone: Boolean
        get() = bool("backupDone", false)
        set(v) = setBool("backupDone", v)

    var reported: Set<String>
        get() = read("reported", SetSerializer(String.serializer())).orEmpty()
        set(v) = write("reported", SetSerializer(String.serializer()), v)

    var hideWidgetAmount: Boolean
        get() = bool("hideWidget", false)
        set(v) = setBool("hideWidget", v)

    /** The eye on Home: amounts shown as dots on Home and Assets, for checking the wallet in public. */
    var hideAmounts: Boolean
        get() = bool("hideAmounts", false)
        set(v) = setBool("hideAmounts", v)

    /** Street / travel mode: a $50 daily limit, amounts hidden (app and widget), the lock at every return. */
    var streetMode: Boolean
        get() = bool("streetMode", false)
        set(v) = setBool("streetMode", v)

    /** Sends and swaps paused, like freezing a bank card. Only the person themselves can lift it. */
    var sendsPaused: Boolean
        get() = bool("sendsPaused", false)
        set(v) = setBool("sendsPaused", v)

    var snapshot: Snapshot?
        get() = read("snapshot", Snapshot.serializer())
        set(v) = write("snapshot", Snapshot.serializer(), v)

    /**
     * The newest page of the history, already written out ("+0.5 SOL"). Lines saved by an older version may
     * carry French decimals ("0,5 SOL"): without the English mark they are dropped and read again.
     */
    var activity: List<ActivityLine>
        get() = if (prefs.getString("activityFormat", null) != ACTIVITY_FORMAT) emptyList()
        else read("activity", ListSerializer(ActivityLine.serializer())).orEmpty()
        set(v) {
            write("activity", ListSerializer(ActivityLine.serializer()), v)
            prefs.edit().putString("activityFormat", ACTIVITY_FORMAT).apply()
        }

    /** Forgets the wallet: used by "Unlink this wallet from Serein". Settings like the lock stay. */
    fun forgetWallet() {
        prefs.edit().remove("owner").remove("authToken").remove("walletName").remove("snapshot").remove("activity").remove("activityFormat")
            .remove("pastRecipients").putBoolean("onboarded", false).apply()
    }

    /** Names for addresses: contacts first, then past recipients shown short. */
    fun knownNames(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        pastRecipients.forEach { out[it] = app.serein.wallet.core.Fmt.short(it) }
        contacts.forEach { out[it.address] = it.name }
        return out
    }
}

/** Marks activity lines written in English, the app's only language. */
private const val ACTIVITY_FORMAT = "en"
