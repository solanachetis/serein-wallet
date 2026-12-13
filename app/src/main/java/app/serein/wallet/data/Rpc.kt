package app.serein.wallet.data

import app.serein.wallet.core.ChainTx
import app.serein.wallet.core.HttpStatusException
import app.serein.wallet.core.Programs
import app.serein.wallet.core.RecipientKind
import app.serein.wallet.core.RpcException
import app.serein.wallet.core.TokenBal
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.math.BigInteger
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.Base64

/** A token account of the wallet, read from the network. */
data class TokenAccount(
    val address: String,
    val program: String,
    val mint: String,
    val units: Long,
    val decimals: Int,
    val delegate: String?,
    val delegatedUnits: BigInteger,
    val closeAuthority: String? = null,
)

/** [complete]: the network reported on every account asked for (an account that doesn't exist counts, as null). */
data class SimResult(val err: String?, val logs: List<String>, val lamports: List<Long?>, val data: List<ByteArray?>, val complete: Boolean = true)

data class SigInfo(val signature: String, val blockTime: Long?, val failed: Boolean)

/** Solana JSON-RPC through the relay, which keeps the RPC key and only allows the methods a wallet needs. */
class Rpc(private val relay: Relay) {

    private fun p(vararg v: Any?): JsonArray = buildJsonArray {
        v.forEach { add(if (it is JsonElement) it else JsonPrimitive(it?.toString())) }
    }

    private val ids = AtomicInteger(1)

    /**
     * Sends each call on its own (the RPC provider refuses grouped calls), at most 4 at a time, and returns
     * each result or its error, in order. A call refused for being too fast is tried again twice, a bit later.
     */
    fun batch(calls: List<Pair<String, JsonArray>>): List<Result<JsonElement?>> {
        if (calls.size == 1) return listOf(single(calls[0].first, calls[0].second))
        val futures = calls.map { (m, params) -> pool.submit(Callable { single(m, params) }) }
        return futures.map { it.get() }
    }

    private fun single(method: String, params: JsonArray): Result<JsonElement?> {
        for (attempt in 0..2) {
            val body = buildJsonObject { put("jsonrpc", "2.0"); put("id", ids.getAndIncrement()); put("method", method); put("params", params) }
            val busy = try {
                val answer = relay.post("/api/rpc", body)
                val err = answer["error"]
                if (err == null) return Result.success(answer["result"])
                val code = err["code"].lng?.toInt() ?: -1
                if (code != 429) return Result.failure(RpcException(code, err["message"].str ?: ""))
                true
            } catch (e: HttpStatusException) {
                if (e.code != 429) return Result.failure(e)
                true
            } catch (e: Throwable) {
                return Result.failure(e)
            }
            if (busy && attempt < 2) Thread.sleep(800L * (attempt + 1))
        }
        return Result.failure(RpcException(429, "Too many requests"))
    }

    fun call(method: String, params: JsonArray): JsonElement? = batch(listOf(method to params)).single().getOrThrow()

    /** SOL balance (lamports) and every token account (Token and Token-2022), in one request. */
    fun balanceAndTokens(owner: String): Pair<Long, List<TokenAccount>> {
        val parsed = buildJsonObject { put("encoding", "jsonParsed"); put("commitment", "confirmed") }
        val r = batch(
            listOf(
                "getBalance" to p(owner, buildJsonObject { put("commitment", "confirmed") }),
                "getTokenAccountsByOwner" to p(owner, buildJsonObject { put("programId", Programs.TOKEN.base58()) }, parsed),
                "getTokenAccountsByOwner" to p(owner, buildJsonObject { put("programId", Programs.TOKEN_2022.base58()) }, parsed),
            ),
        )
        val lamports = r[0].getOrThrow()["value"].lng ?: 0L
        val accounts = listOf(Programs.TOKEN.base58() to r[1], Programs.TOKEN_2022.base58() to r[2]).flatMap { (program, res) ->
            (res.getOrThrow()["value"].arr ?: JsonArray(emptyList())).mapNotNull { item ->
                val info = item["account"]["data"]["parsed"]["info"]
                val amount = info["tokenAmount"]
                TokenAccount(
                    address = item["pubkey"].str ?: return@mapNotNull null,
                    program = program,
                    mint = info["mint"].str ?: return@mapNotNull null,
                    units = amount["amount"].str?.toBigIntegerOrNull()?.min(BigInteger.valueOf(Long.MAX_VALUE))?.toLong() ?: 0L,
                    decimals = amount["decimals"].lng?.toInt() ?: 0,
                    delegate = info["delegate"].str,
                    delegatedUnits = info["delegatedAmount"]["amount"].str?.toBigIntegerOrNull() ?: BigInteger.ZERO,
                    closeAuthority = info["closeAuthority"].str,
                )
            }
        }
        return lamports to accounts
    }

    fun latestBlockhash(): String =
        call("getLatestBlockhash", p(buildJsonObject { put("commitment", "confirmed") }))["value"]["blockhash"].str
            ?: throw RpcException(-1, "No blockhash")

    /** What the address is: someone's wallet, a brand-new address, a token account or a program. */
    fun recipientKind(address: String): RecipientKind {
        val v = call(
            "getAccountInfo",
            p(address, buildJsonObject {
                put("encoding", "base64"); put("commitment", "confirmed")
                putJsonObject("dataSlice") { put("offset", 0); put("length", 0) }
            }),
        )["value"]
        if (v == null || v.obj == null) return RecipientKind.NEW_ADDRESS
        val owner = v["owner"].str
        return when {
            v["executable"].bool == true -> RecipientKind.PROGRAM
            owner == Programs.TOKEN.base58() || owner == Programs.TOKEN_2022.base58() -> RecipientKind.TOKEN_ACCOUNT
            owner == Programs.SYSTEM.base58() -> RecipientKind.WALLET
            else -> RecipientKind.PROGRAM
        }
    }

    /** The token program that owns [mint] and its number of decimals; null when it isn't a token. */
    fun mintInfo(mint: String): Pair<String, Int>? {
        val v = call(
            "getAccountInfo",
            p(mint, buildJsonObject {
                put("encoding", "base64"); put("commitment", "confirmed")
                // A mint's decimals are its 45th byte, in both token programs.
                putJsonObject("dataSlice") { put("offset", 44); put("length", 1) }
            }),
        )["value"]
        if (v == null || v.obj == null) return null
        val owner = v["owner"].str ?: return null
        if (owner != Programs.TOKEN.base58() && owner != Programs.TOKEN_2022.base58()) return null
        val b = v["data"].arr?.getOrNull(0).str?.let { Base64.getDecoder().decode(it) } ?: return null
        return owner to (b.firstOrNull()?.toInt()?.and(0xFF) ?: return null)
    }

    /** An account's raw data, or null when the account doesn't exist. */
    fun accountData(address: String): ByteArray? {
        val v = call("getAccountInfo", p(address, buildJsonObject { put("encoding", "base64"); put("commitment", "confirmed") }))["value"]
        if (v == null || v.obj == null) return null
        return v["data"].arr?.getOrNull(0).str?.let { Base64.getDecoder().decode(it) }
    }

    /** Several accounts' raw data, one call per 100 and in order; null for an account that doesn't exist. */
    fun accountsData(addresses: List<String>): List<ByteArray?> = addresses.chunked(100).flatMap { part ->
        val list = buildJsonArray { part.forEach { add(JsonPrimitive(it)) } }
        val v = call("getMultipleAccounts", p(list, buildJsonObject { put("encoding", "base64"); put("commitment", "confirmed") }))["value"].arr
        part.indices.map { i ->
            v?.getOrNull(i)?.takeIf { it.obj != null }?.get("data").arr?.getOrNull(0).str?.let { Base64.getDecoder().decode(it) }
        }
    }

    /** The token account holding the most of [mint]: for an NFT, the one that holds it. */
    fun largestTokenAccount(mint: String): String? =
        call("getTokenLargestAccounts", p(mint, buildJsonObject { put("commitment", "confirmed") }))["value"].arr
            ?.firstOrNull { (it["amount"].str ?: "0") != "0" }?.get("address").str

    fun feeForMessage(message: ByteArray): Long? =
        call("getFeeForMessage", p(Base64.getEncoder().encodeToString(message), buildJsonObject { put("commitment", "confirmed") }))["value"].lng

    /** Runs the transaction without sending it, and returns how [addresses] would look afterwards. */
    fun simulate(transaction: ByteArray, addresses: List<String>): SimResult {
        val v = call(
            "simulateTransaction",
            p(Base64.getEncoder().encodeToString(transaction), buildJsonObject {
                put("encoding", "base64"); put("sigVerify", false); put("replaceRecentBlockhash", true); put("commitment", "confirmed")
                putJsonObject("accounts") {
                    put("encoding", "base64")
                    putJsonArray("addresses") { addresses.forEach { add(JsonPrimitive(it)) } }
                }
            }),
        )["value"]
        val err = v["err"]?.takeIf { it.obj != null || it.str != null }?.toString()
        val logs = v["logs"].arr?.mapNotNull { it.str }.orEmpty()
        val accounts = v["accounts"].arr?.toList().orEmpty()
        return SimResult(
            err = err,
            logs = logs,
            complete = accounts.size == addresses.size,
            lamports = addresses.indices.map { accounts.getOrNull(it)?.get("lamports")?.lng },
            data = addresses.indices.map { i ->
                accounts.getOrNull(i)?.get("data")?.arr?.firstOrNull()?.str?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            },
        )
    }

    /** The wallet's latest signatures, newest first; with [before], the ones older than that signature. */
    fun signatures(owner: String, limit: Int = 25, before: String? = null): List<SigInfo> =
        call("getSignaturesForAddress", p(owner, buildJsonObject {
            put("limit", limit)
            put("commitment", "confirmed")
            before?.let { put("before", it) }
        })).arr.orEmpty()
            .mapNotNull { s ->
                SigInfo(s["signature"].str ?: return@mapNotNull null, s["blockTime"].lng, s["err"]?.let { it.obj != null || it.str != null } == true)
            }

    fun transactions(signatures: List<String>): List<ChainTx?> {
        val opts = buildJsonObject { put("encoding", "json"); put("maxSupportedTransactionVersion", 0); put("commitment", "confirmed") }
        return batch(signatures.map { "getTransaction" to p(it, opts) }).mapIndexed { i, r ->
            r.getOrNull()?.let { parseTx(signatures[i], it) }
        }
    }

    /** "confirmed", "finalized", "failed", or null while the network has not seen it. */
    fun status(signature: String): String? {
        val s = call("getSignatureStatuses", p(buildJsonArray { add(JsonPrimitive(signature)) }, buildJsonObject { put("searchTransactionHistory", true) }))["value"].arr?.firstOrNull()
        if (s == null || s.obj == null) return null
        if (s["err"]?.let { it.obj != null || it.str != null } == true) return "failed"
        return s["confirmationStatus"].str
    }

    companion object {
        fun parseTx(signature: String, r: JsonElement): ChainTx? {
            val meta = r["meta"] ?: return null
            val keys = r["transaction"]["message"]["accountKeys"].arr?.mapNotNull { it.str }.orEmpty() +
                meta["loadedAddresses"]["writable"].arr?.mapNotNull { it.str }.orEmpty() +
                meta["loadedAddresses"]["readonly"].arr?.mapNotNull { it.str }.orEmpty()
            fun bals(e: JsonElement?) = e.arr?.mapNotNull { b ->
                TokenBal(
                    accountIndex = b["accountIndex"].lng?.toInt() ?: return@mapNotNull null,
                    mint = b["mint"].str ?: return@mapNotNull null,
                    owner = b["owner"].str,
                    uiAmount = b["uiTokenAmount"]["uiAmountString"].dbl ?: b["uiTokenAmount"]["uiAmount"].dbl,
                    decimals = b["uiTokenAmount"]["decimals"].lng?.toInt(),
                )
            }.orEmpty()
            return ChainTx(
                signature = signature,
                blockTime = r["blockTime"].lng,
                failed = meta["err"]?.let { it.obj != null || it.str != null } == true,
                accountKeys = keys,
                preBalances = meta["preBalances"].arr?.mapNotNull { it.lng }.orEmpty(),
                postBalances = meta["postBalances"].arr?.mapNotNull { it.lng }.orEmpty(),
                fee = meta["fee"].lng ?: 0,
                preTokenBalances = bals(meta["preTokenBalances"]),
                postTokenBalances = bals(meta["postTokenBalances"]),
            )
        }
    }
}

/** Shared by every Rpc: 4 calls at most in flight, so the provider's per-second limit is respected. */
private val pool = Executors.newFixedThreadPool(4)

private fun JsonArray?.orEmpty(): List<JsonElement> = this?.toList() ?: emptyList()
