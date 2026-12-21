package labs.satoru.tvagent

import java.net.InetAddress
import org.json.JSONArray
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.*
import org.junit.Test

class PairingTest {
    private val loop = InetAddress.getByName("127.0.0.1")
    private val dummy = "sk-" + "x".repeat(32)

    private fun encrypt(url: URI, data: String): ByteArray {
        val key = Base64.getUrlDecoder().decode(url.fragment.split('.')[1])
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        return iv + Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            doFinal(data.toByteArray())
        }
    }
    private fun send(url: URI, bytes: ByteArray, origin: String = "http://" + url.authority): String =
        Socket(loop, url.port).use { socket ->
            socket.soTimeout = 3000
            val header = listOf("POST /push HTTP/1.1", "Host: " + url.authority, "Origin: $origin",
                "Content-Type: application/octet-stream", "Content-Length: " + bytes.size, "", "").joinToString("\r\n")
            socket.getOutputStream().write(header.toByteArray() + bytes)
            socket.getInputStream().bufferedReader().readLine()
        }

    @Test fun onlyAuthenticatedSameOriginPushIsAcceptedAndListenerCloses() {
        Pairing(loop, { error("not used") }).use { server ->
            val url = URI(server.listen(Provider.ZHIPU))
            assertFalse(dummy in url.toString())
            val receiver = FutureTask { server.receive() }
            Thread(receiver).start()
            val valid = encrypt(url, JSONArray().put(Provider.DEEPSEEK.fields()).put("012345").put(dummy).toString())
            assertTrue("400" in send(url, valid, "http://other.invalid"))
            assertTrue("400" in send(url, valid.clone().apply { this[4]++ }))
            assertTrue("400" in send(url, encrypt(url, "zhipu\n012345\n$dummy")))
            assertTrue("400" in send(url, encrypt(url, "unknown\n012345\n$dummy")))
            assertTrue("202" in send(url, valid))
            requireNotNull(receiver.get(3,TimeUnit.SECONDS)).use {
                assertEquals(Provider.DEEPSEEK, it.provider)
                assertEquals("012345", it.code)
            }
            assertThrows(java.io.IOException::class.java) { send(url, valid) }
        }
    }

    @Test fun approvedDisclosureIsEncryptedBoundToOneRequestAndDoesNotConsumeThePush() {
        val p = Provider.ZHIPU
        val checks = PhoneChecks(p, { dummy }, { it == "123456" })
        Pairing(loop, { error("not used") }, checks = checks).use { server ->
            val url = URI(server.listen(p))
            val receiver = FutureTask { server.receive() }
            Thread(receiver).start()
            val fields = JSONArray().put(p.fields()).put("123456").put("")
            val request = encrypt(url, fields.put("reveal").toString())
            fun exchange(): ByteArray = Socket(loop, url.port).use { socket ->
                socket.soTimeout = 3000
                val header = listOf("POST /check HTTP/1.1", "Host: " + url.authority,
                    "Origin: http://" + url.authority, "Content-Type: application/octet-stream",
                    "Content-Length: " + request.size, "", "").joinToString("\r\n")
                socket.getOutputStream().write(header.toByteArray() + request)
                socket.getInputStream().readBytes()
            }
            val raw = exchange()
            val text = String(raw, Charsets.ISO_8859_1)
            assertTrue(text.startsWith("HTTP/1.1 200"))
            assertFalse(dummy in text)
            val bytes = raw.copyOfRange(text.indexOf("\r\n\r\n") + 4, raw.size)
            val key = Base64.getUrlDecoder().decode(url.fragment.split('.')[1])
            fun decrypt(aad: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, bytes, 0, 12))
                updateAAD(aad)
                String(doFinal(bytes, 12, bytes.size - 12))
            }
            assertThrows(javax.crypto.AEADBadTagException::class.java) { decrypt(ByteArray(12)) }
            assertEquals(dummy, org.json.JSONObject(decrypt(request.copyOf(12))).getString("value"))
            assertTrue(String(exchange()).startsWith("HTTP/1.1 400"))
            fields.remove(3)
            assertTrue("202" in send(url, encrypt(url, fields.toString())))
            requireNotNull(receiver.get(3, TimeUnit.SECONDS)).use { assertEquals(p, it.provider) }
        }
    }

    @Test fun timeoutRejectsUnusedQr() {
        var time = 0L
        Pairing(loop, { byteArrayOf() }, { time }).use {
            it.listen(Provider.ZHIPU)
            time = TimeUnit.SECONDS.toNanos(180)
            assertEquals(0L, it.seconds)
            assertNull(it.receive())
        }
    }

    @Test fun providerPayloadsDoNotMixOptionsOrCredentials() {
        assertFalse(Provider.ZHIPU.accepts(""))
        assertFalse(Provider.DEEPSEEK.accepts(dummy + "\r\n"))
        assertFalse(Provider.DEEPSEEK.accepts("key with spaces"))
        val z = payload(Provider.ZHIPU, "json", "payload")
        val d = payload(Provider.DEEPSEEK, "json", "payload")
        assertEquals("glm-4-flash-250414", z.getString("model"))
        assertEquals("deepseek-flash", d.getString("model"))
        assertFalse(z.has("thinking") || d.has("do_sample"))
        assertEquals("disabled", d.getJSONObject("thinking").getString("type"))
        assertEquals("json_object", d.getJSONObject("response_format").getString("type"))
    }
}
