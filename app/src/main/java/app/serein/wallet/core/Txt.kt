package app.serein.wallet.core

import android.content.Context
import androidx.annotation.StringRes

/**
 * A text in the person's language: a string resource (res/values in English, res/values-fr in French)
 * and its arguments. The logic returns these; the screen writes them out, so the logic never needs a Context.
 * An argument can itself be a [Txt].
 */
class Txt(@StringRes val id: Int, vararg val args: Any) {
    fun resolve(context: Context): String =
        if (args.isEmpty()) context.getString(id)
        else context.getString(id, *args.map { if (it is Txt) it.resolve(context) else it }.toTypedArray())

    override fun equals(other: Any?) = other is Txt && other.id == id && other.args.contentEquals(args)
    override fun hashCode() = 31 * id + args.contentHashCode()
    override fun toString() = "Txt($id, ${args.toList()})"
}
