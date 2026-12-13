package app.serein.wallet.core

import androidx.annotation.StringRes
import app.serein.wallet.R
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** What went wrong and what to do, in plain words. Every error the person sees is one of these. */
class UserMessage(val title: Txt, val action: Txt) : Exception() {
    constructor(@StringRes title: Int, @StringRes action: Int) : this(Txt(title), Txt(action))
}

/** The relay answered with an HTTP error. */
class HttpStatusException(val code: Int, val body: String = "") : IOException("HTTP $code")

/** The Solana network refused a request. */
class RpcException(val code: Int, val rpcMessage: String) : IOException("RPC $code")

object Messages {
    val OFFLINE = UserMessage(R.string.err_offline, R.string.err_offline_do)
    val BUSY = UserMessage(R.string.err_busy, R.string.err_busy_do)
    val SERVICE_DOWN = UserMessage(R.string.err_down, R.string.err_down_do)
    val UNSAFE_NETWORK = UserMessage(R.string.err_unsafe, R.string.err_unsafe_do)
    val NO_WALLET = UserMessage(R.string.err_no_wallet, R.string.err_no_wallet_do)
    val DECLINED = UserMessage(R.string.err_declined, R.string.err_declined_do)
    val SIGN_IN_INVALID = UserMessage(R.string.err_signin, R.string.err_signin_do)
    val WRONG_ACCOUNT = UserMessage(R.string.err_wrong_account, R.string.err_wrong_account_do)
    val INSUFFICIENT = UserMessage(R.string.err_insufficient, R.string.err_insufficient_do)
    val FEES = UserMessage(R.string.err_fees, R.string.err_fees_do)
    val EXPIRED = UserMessage(R.string.err_expired, R.string.err_expired_do)
    val INVALID_ADDRESS = UserMessage(R.string.err_invalid_address, R.string.err_invalid_address_do)
    val TOO_SMALL_FOR_NEW = UserMessage(R.string.err_too_small_new, R.string.err_too_small_new_do)
    val PRICE_MOVED = UserMessage(R.string.err_price_moved, R.string.err_price_moved_do)
    val REFUSED = UserMessage(R.string.err_refused, R.string.err_refused_do)
    val NOT_CONFIRMED = UserMessage(R.string.err_not_confirmed, R.string.err_not_confirmed_do)
    val UNKNOWN = UserMessage(R.string.err_unknown, R.string.err_unknown_do)
    val UNCHECKED = UserMessage(R.string.err_unchecked, R.string.err_unchecked_do)
    val HANDS_OVER = UserMessage(R.string.err_hands_over, R.string.err_hands_over_do)

    /** Any failure, turned into words for people. Never shows a technical message. */
    fun of(t: Throwable): UserMessage = when (t) {
        is UserMessage -> t
        is SSLException -> if (t.message?.contains("pin", ignoreCase = true) == true || t.cause?.message?.contains("pin", true) == true) UNSAFE_NETWORK else OFFLINE
        is UnknownHostException, is ConnectException, is SocketTimeoutException -> OFFLINE
        is HttpStatusException -> when {
            t.code == 429 -> BUSY
            t.code >= 500 -> SERVICE_DOWN
            else -> UNKNOWN
        }
        is RpcException -> when {
            t.code == 429 -> BUSY
            t.rpcMessage.contains("blockhash", ignoreCase = true) -> EXPIRED
            else -> SERVICE_DOWN
        }
        is IOException -> OFFLINE
        else -> UNKNOWN
    }

    /** A failed simulation, read from its error and program logs. */
    fun ofSimulation(err: String, logs: List<String>): UserMessage {
        val all = (listOf(err) + logs).joinToString("\n")
        return when {
            all.contains("BlockhashNotFound") -> EXPIRED
            all.contains("InsufficientFundsForFee") -> FEES
            all.contains("InsufficientFundsForRent") -> TOO_SMALL_FOR_NEW
            all.contains("AccountNotFound") -> FEES
            all.contains("Slippage", ignoreCase = true) || all.contains("0x1771") -> PRICE_MOVED
            all.contains("insufficient", ignoreCase = true) -> INSUFFICIENT
            else -> REFUSED
        }
    }
}
