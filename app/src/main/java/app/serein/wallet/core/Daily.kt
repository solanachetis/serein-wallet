package app.serein.wallet.core

import app.serein.wallet.R
import kotlinx.serialization.Serializable

/** Days in a row the person opened the wallet. Stopping costs nothing: it just starts again at 1. */
@Serializable
data class Streak(val count: Int = 0, val lastDay: Long = -1) {
    fun visit(today: Long): Streak = when {
        today == lastDay -> this
        today == lastDay + 1 -> Streak(count + 1, today)
        else -> Streak(1, today)
    }

    fun text(): Txt = if (count >= 2) Txt(R.string.streak_days, count) else Txt(R.string.streak_hello)
}

@Serializable
data class Goal(val targetUsd: Double, val label: String = "") {
    fun progress(totalUsd: Double): Float = if (targetUsd <= 0) 0f else (totalUsd / targetUsd).toFloat().coerceIn(0f, 1f)
    fun title(): Txt = if (label.isBlank()) Txt(R.string.goal_reach, Fmt.usdWhole(targetUsd)) else Txt(R.string.raw_text, label)
}

/** A short useful fact for the day (res string-array daily_facts). The same one all day, a new one the next day. */
object DailyFacts {
    fun index(epochDay: Long, count: Int): Int = (epochDay % count).toInt().let { if (it < 0) it + count else it }
}
