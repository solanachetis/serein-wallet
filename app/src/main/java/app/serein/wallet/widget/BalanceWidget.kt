package app.serein.wallet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.serein.wallet.MainActivity
import app.serein.wallet.R
import app.serein.wallet.app
import app.serein.wallet.core.Fmt

/** Home-screen widget: the balance and its 24 h change, from the last saved reading. Never a network call of its own. */
class BalanceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = render(context, manager, ids)

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BalanceWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val store = context.app.store
            val snap = store.snapshot
            val views = RemoteViews(context.packageName, R.layout.widget_balance)
            when {
                snap == null -> {
                    views.setTextViewText(R.id.widget_balance, context.getString(R.string.no_value))
                    views.setTextViewText(R.id.widget_change, context.getString(R.string.wd_start))
                }
                store.hideWidgetAmount || store.streetMode -> {
                    views.setTextViewText(R.id.widget_balance, context.getString(R.string.wd_masked))
                    views.setTextViewText(R.id.widget_change, context.getString(R.string.wd_hidden))
                }
                else -> {
                    views.setTextViewText(R.id.widget_balance, Fmt.usd(snap.totalUsd))
                    val pct = snap.change24hPct
                    views.setTextViewText(R.id.widget_change, if (pct == null) context.getString(R.string.updated_ago, Fmt.ago(snap.savedAt).resolve(context)) else context.getString(R.string.home_24h, Fmt.pct(pct)))
                    views.setTextColor(
                        R.id.widget_change,
                        context.getColor(
                            when {
                                pct != null && Fmt.isFlat(pct) -> R.color.muted
                                (pct ?: 0.0) >= 0 -> R.color.positive
                                else -> R.color.negative
                            },
                        ),
                    )
                }
            }
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            manager.updateAppWidget(ids, views)
        }
    }
}
