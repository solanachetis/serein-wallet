package app.serein.wallet.data

import app.serein.wallet.core.HttpStatusException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Sends one HTTP request and returns the body. Throws [HttpStatusException] for any non-2xx answer. */
fun interface Transport {
    fun send(method: String, url: String, body: String?, headers: Map<String, String>): String
}

/**
 * The platform HTTP client. Certificate pinning and the "HTTPS only" rule come from
 * res/xml/network_security_config.xml, which Android applies to every connection the app opens.
 */
object UrlTransport : Transport {
    private const val MAX_BYTES = 3 * 1024 * 1024

    override fun send(method: String, url: String, body: String?, headers: Map<String, String>): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.instanceFollowRedirects = false
            c.useCaches = false
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.use { s ->
                val bytes = s.readNBytesCompat(MAX_BYTES + 1)
                if (bytes.size > MAX_BYTES) throw IOException("Answer too large")
                String(bytes)
            }.orEmpty()
            if (code !in 200..299) throw HttpStatusException(code, text.take(2_000))
            return text
        } finally {
            c.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/**
 * The app's only server: it holds the API keys (CoinGecko, Jupiter, RPC), so the APK holds none.
 * The RPC route only answers requests that carry the relay's own address as Origin.
 */
class Relay(val base: String, private val transport: Transport = UrlTransport) {
    private val headers = mapOf("Origin" to base, "Accept" to "application/json", "Content-Type" to "application/json")

    fun get(path: String): JsonElement = Json.parseToJsonElement(transport.send("GET", base + path, null, headers))

    fun post(path: String, body: JsonElement): JsonElement =
        Json.parseToJsonElement(transport.send("POST", base + path, body.toString(), headers))
}

// Small readers for JSON trees: a missing or odd field gives null, never a crash.
val JsonElement?.obj: JsonObject? get() = this as? JsonObject
val JsonElement?.arr: JsonArray? get() = this as? JsonArray
val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
val JsonElement?.dbl: Double? get() = str?.toDoubleOrNull()?.takeIf { it.isFinite() }
val JsonElement?.lng: Long? get() = str?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
val JsonElement?.bool: Boolean? get() = str?.toBooleanStrictOrNull()
operator fun JsonElement?.get(key: String): JsonElement? = obj?.get(key)
