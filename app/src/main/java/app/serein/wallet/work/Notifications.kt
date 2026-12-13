package app.serein.wallet.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.serein.wallet.MainActivity
import app.serein.wallet.R
import app.serein.wallet.app
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.PoolWatch
import app.serein.wallet.core.PoolWatchState
import app.serein.wallet.widget.BalanceWidget
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Notifications {
    const val DAILY = "daily"
    const val ALERTS = "alerts"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        // The daily summary is silent on purpose: calm, never pushy.
        nm.createNotificationChannel(NotificationChannel(DAILY, context.getString(R.string.al_daily), NotificationManager.IMPORTANCE_LOW).apply {
            description = context.getString(R.string.ntf_daily_desc)
        })
        nm.createNotificationChannel(NotificationChannel(ALERTS, context.getString(R.string.al_price_alerts), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = context.getString(R.string.ntf_alerts_desc)
        })
    }

    fun allowed(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun show(context: Context, channel: String, id: Int, title: String, text: String) {
        // Checked here, next to notify(), so the check is plain to see (and to lint).
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            // Amounts stay hidden on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_notification).setContentTitle("Serein").build())
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}

object Scheduler {
    private const val DAILY_WORK = "daily-summary"
    private const val ALERT_WORK = "price-alerts"
    private const val POOL_WORK = "pool-watch"

    /** Plans the next daily summary at the chosen time, or cancels it. */
    fun daily(context: Context) {
        val store = context.app.store
        val wm = WorkManager.getInstance(context)
        if (!store.reminderEnabled) {
            wm.cancelUniqueWork(DAILY_WORK)
            return
        }
        val now = LocalDateTime.now()
        val at = now.toLocalDate().atStartOfDay().plusMinutes(store.reminderMinutes.toLong())
        val next = if (at.isAfter(now.plusSeconds(30))) at else at.plusDays(1)
        val delay = Duration.between(now, next).toMillis()
        wm.enqueueUniqueWork(
            DAILY_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<DailySummaryWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build(),
        )
    }

    /** Checks prices every 15 minutes while at least one alert waits; stops when none does. */
    fun alerts(context: Context) {
        val wm = WorkManager.getInstance(context)
        if (context.app.store.alerts.none { !it.triggered }) {
            wm.cancelUniqueWork(ALERT_WORK)
            return
        }
        wm.enqueueUniquePeriodicWork(
            ALERT_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PriceAlertWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    /** Watches the money in the pools of the lesser-known tokens held, about once an hour, while the setting is on. */
    fun poolWatch(context: Context) {
        val wm = WorkManager.getInstance(context)
        if (!context.app.store.poolWatchEnabled) {
            wm.cancelUniqueWork(POOL_WORK)
            return
        }
        wm.enqueueUniquePeriodicWork(
            POOL_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PoolWatchWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }
}

/** Reads the money in each watched token's pools and warns once when half of it or more left within a day. */
class PoolWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val store = app.store
        if (!store.poolWatchEnabled) return Result.success()
        val snapshot = store.snapshot
        val watched = PoolWatch.watched(snapshot)
        if (watched.isEmpty()) {
            store.poolWatch = PoolWatchState()
            return Result.success()
        }
        val readings = runCatching { app.market.tokens(watched).value }.getOrElse { return Result.retry() }
            .mapNotNull { t -> t.liquidityUsd?.let { t.mint to it } }.toMap()
        val (next, drops) = PoolWatch.update(store.poolWatch, watched, readings, System.currentTimeMillis())
        store.poolWatch = next
        val ctx = applicationContext
        drops.forEach { d ->
            val symbol = snapshot?.holding(d.mint)?.symbol ?: Fmt.short(d.mint)
            Notifications.show(
                ctx, Notifications.ALERTS, 2_000 + (d.mint.hashCode() and 0xFFF),
                ctx.getString(R.string.ntf_pool_title, symbol),
                ctx.getString(R.string.ntf_pool_text, Fmt.usdShort(d.fromUsd), Fmt.usdShort(d.toUsd)),
            )
        }
        return Result.success()
    }
}

/** One calm notification a day at most: the balance and its 24 h change. Never urgency, never fear. */
class DailySummaryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val store = app.store
        val today = LocalDate.now().toEpochDay()
        if (store.reminderEnabled && store.lastReminderDay != today) {
            val owner = store.owner
            val snap = owner?.let { o -> runCatching { app.loader.load(o, store.reported, store.snapshot) }.getOrNull() }
            snap?.let { store.snapshot = it; BalanceWidget.refresh(applicationContext) }
            val ctx = applicationContext
            // Street mode or a hidden amount: the balance stays off the lock screen, like on the widget.
            val hide = store.streetMode || store.hideAmounts || store.hideWidgetAmount
            val text = (if (hide) null else snap ?: store.snapshot)?.let { s ->
                s.change24hPct?.let { ctx.getString(R.string.ntf_daily_balance_pct, Fmt.usd(s.totalUsd), Fmt.pct(it)) }
                    ?: ctx.getString(R.string.ntf_daily_balance, Fmt.usd(s.totalUsd))
            } ?: ctx.getString(R.string.ntf_daily_plain)
            Notifications.show(ctx, Notifications.DAILY, 1, ctx.getString(R.string.al_daily), text)
            store.lastReminderDay = today
        }
        Scheduler.daily(applicationContext)
        return Result.success()
    }
}

/** Compares current prices with the alerts and notifies once per alert. */
class PriceAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val store = app.store
        val waiting = store.alerts.filter { !it.triggered }
        if (waiting.isEmpty()) {
            Scheduler.alerts(applicationContext)
            return Result.success()
        }
        // Listed coins by coin id; other tokens by mint, from their trades on chain.
        val byCoin = waiting.filter { it.mint == null }.map { it.coinId }.distinct()
        val byMint = waiting.mapNotNull { it.mint }.distinct()
        val prices = runCatching {
            (if (byCoin.isEmpty()) emptyMap() else app.market.prices(byCoin)) + (if (byMint.isEmpty()) emptyMap() else app.market.tokenPrices(byMint))
        }.getOrElse { return Result.retry() }
        fun priceOf(a: app.serein.wallet.data.PriceAlert) = prices[a.mint ?: a.coinId]?.usd
        val hit = waiting.filter { a ->
            val p = priceOf(a) ?: return@filter false
            if (a.above) p >= a.targetUsd else p <= a.targetUsd
        }
        hit.forEach { a ->
            val p = priceOf(a) ?: a.targetUsd
            val ctx = applicationContext
            Notifications.show(
                ctx, Notifications.ALERTS, 1000 + (a.id % 100_000).toInt(),
                ctx.getString(R.string.ntf_alert_title, a.symbol),
                ctx.getString(if (a.above) R.string.ntf_alert_above else R.string.ntf_alert_below, a.symbol, Fmt.price(a.targetUsd), Fmt.price(p)),
            )
        }
        if (hit.isNotEmpty()) {
            val ids = hit.map { it.id }.toSet()
            val now = System.currentTimeMillis()
            store.alerts = store.alerts.map { if (it.id in ids) it.copy(triggered = true, triggeredAt = now) else it }
        }
        Scheduler.alerts(applicationContext)
        return Result.success()
    }
}
