package labs.satoru.tvagent

import org.json.JSONArray
import java.io.BufferedInputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** One final push per QR. Drafts are discarded unless explicitly approved. */
internal class PhoneDraft(val provider: Provider, val code: String, private val bytes: ByteArray) : Closeable {
    fun applyTo(dir: java.io.File) = ModelKey.save(dir, provider, String(bytes, Charsets.US_ASCII))
    override fun close() = bytes.fill(0)
}

internal class Pairing(
    private val address: InetAddress,
    private val page: (String) -> ByteArray,
    private val now: () -> Long = System::nanoTime,
    private val checks: PhoneChecks? = null
) : Closeable {
    private val nonces = mutableSetOf<String>()
    private val secret = ByteArray(32).also(SecureRandom()::nextBytes)
    private val server = ServerSocket()
    private val deadline = now() + TimeUnit.SECONDS.toNanos(180)
    @Volatile private var stopped = false
    @Volatile private var client: Socket? = null
    private val host get() = requireNotNull(address.hostAddress) + ":" + server.localPort
    val seconds get() = ((deadline - now()).coerceAtLeast(0) + 999999999L) / 1000000000L
    private val active get() = !stopped && now() < deadline

    fun listen(provider: Provider?): String {
        check(address.isSiteLocalAddress || address.isLoopbackAddress)
        server.bind(InetSocketAddress(address, 0), 4)
        server.soTimeout = 750
        val b64 = Base64.getUrlEncoder().withoutPadding()
        // Optional, non-credential form defaults stay in the URL fragment.
        val defaults = provider?.fields()?.put(checks?.canReuse(provider) == true)?.toString()?.toByteArray(Charsets.UTF_8)
            ?.let { b64.encodeToString(it) }.orEmpty()
        return "http://$host/#1." + b64.encodeToString(secret) + "." + defaults
    }

    private fun process(socket: Socket, body: ByteArray, push: Boolean): PhoneDraft? {
        require(body.size in 40..4096)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, body, 0, 12))
        val plain = cipher.doFinal(body, 12, body.size - 12)
        try {
            val message = JSONArray(String(plain, Charsets.UTF_8))
            require(nonces.size < 32 && nonces.add(Base64.getEncoder().encodeToString(body.copyOf(12))))
            require(message.length() == (if (push) 3 else 4) && message.opt(1) is String && message.opt(2) is String)
            val provider = Provider.fromFields(message.getJSONArray(0))
            val code = message.getString(1)
            val key = message.getString(2)
            require(code.matches(Regex("[0-9]{6}")))
            require(provider.accepts(key) || (key.isEmpty() && checks?.canReuse(provider) == true))
            if (push) {
                val draft = PhoneDraft(provider, code, key.toByteArray(Charsets.US_ASCII))
                runCatching { respond(socket, "202 Accepted") }
                return draft
            }
            val result = requireNotNull(checks).execute(message.getString(3), provider, code, key)
            require(active)
            // Bind the encrypted response to this request, including explicit reveal approvals.
            val response = Cipher.getInstance("AES/GCM/NoPadding")
            response.init(Cipher.ENCRYPT_MODE, SecretKeySpec(secret, "AES"))
            response.updateAAD(body, 0, 12)
            val reply = result.toString().toByteArray(Charsets.UTF_8)
            try {
                respond(socket, "200 OK", "application/octet-stream", response.iv + response.doFinal(reply))
            } finally { reply.fill(0) }
            return null
        } finally { plain.fill(0) }
    }

    /** Short, bounded HTTP/1.1 exchanges. Only the QR holder can construct a valid POST. */
    fun receive(): PhoneDraft? {
        try {
            while (active) {
                val socket = try { server.accept() } catch (_: java.net.SocketTimeoutException) { continue }
                client = socket
                socket.use {
                    try {
                        if (!active) return null
                        socket.soTimeout = 2000
                        val draft = handle(socket)
                        if (draft != null) {
                            if (active) return draft
                            draft.close()
                        }
                    } catch (_: Exception) {
                        runCatching { respond(socket, "400 Bad Request") }
                    } finally { client = null }
                }
            }
        } catch (_: java.io.IOException) {
            // Closing the activity interrupts accept/read.
        } finally { close() }
        return null
    }

    private fun handle(socket: Socket): PhoneDraft? {
        val input = BufferedInputStream(socket.getInputStream())
        val end = now() + TimeUnit.SECONDS.toNanos(4)
        var budget = 8192
        fun line(): String {
            val s = StringBuilder()
            while (--budget > 0 && active && now() < end) {
                val c = input.read()
                if (c == 13) {
                    require(input.read() == 10)
                    return s.toString()
                }
                require(c in 32..126 || c == 9)
                s.append(c.toChar())
            }
            error("Header limit")
        }
        val request = line()
        val headers = mutableMapOf<String, String>()
        while (true) {
            val field = line()
            if (field.isEmpty()) break
            val key = field.substringBefore(':').lowercase()
            require(':' in field && key.isNotBlank())
            if (key in setOf("host", "content-length", "content-type", "origin")) require(key !in headers)
            headers[key] = field.substringAfter(':').trim()
        }
        require(headers["host"] == host && "transfer-encoding" !in headers)
        when (request) {
            "GET / HTTP/1.1" -> respond(socket, "200 OK", "text/html", page("index.html"))
            "GET /app.js HTTP/1.1" -> respond(socket, "200 OK", "text/javascript", page("app.js"))
            "GET /gcm.js HTTP/1.1" -> respond(socket, "200 OK", "text/javascript", page("gcm.js"))
            "POST /push HTTP/1.1", "POST /check HTTP/1.1" -> {
                require(headers["origin"] == "http://$host")
                require(headers["content-type"] == "application/octet-stream")
                val length = headers["content-length"]?.toIntOrNull() ?: error("Missing length")
                require(length in 40..4096)
                val body = ByteArray(length)
                var n = 0
                while (n < length) {
                    require(active && now() < end)
                    val count = input.read(body, n, length - n)
                    require(count > 0)
                    n += count
                }
                return process(socket, body, request == "POST /push HTTP/1.1")
            }
            else -> respond(socket, "404 Not Found")
        }
        return null
    }

    private fun respond(socket: Socket, status: String, type: String = "text/plain", body: ByteArray = byteArrayOf()) {
        val headers = listOf("HTTP/1.1 $status", "Content-Type: $type; charset=utf-8",
            "Content-Length: " + body.size, "Connection: close", "Cache-Control: no-store",
            "X-Content-Type-Options: nosniff", "Referrer-Policy: same-origin", "X-Frame-Options: DENY",
            "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
        val output = socket.getOutputStream()
        output.write((headers.joinToString("\r\n") + "\r\n\r\n").toByteArray(Charsets.US_ASCII))
        output.write(body)
        output.flush()
    }

    override fun close() {
        stopped = true
        runCatching { server.close() }
        runCatching { client?.close() }
        secret.fill(0)
    }
}
