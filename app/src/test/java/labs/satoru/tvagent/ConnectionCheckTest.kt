package labs.satoru.tvagent

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException

class ConnectionCheckTest {
    private val provider = Provider.create("自定义", "https://example.test/open/v1", "text-2")
    private val key = "test-credential"

    @Test fun inventoryUsesSiblingPathWithoutPromptAndFiltersInvalidIds() {
        val result = ConnectionCheck.run(provider, key, false) { url, value, body ->
            assertEquals("https://example.test/open/v1/models", url)
            assertEquals(key, value)
            assertNull(body)
            200 to """{"data":[{"id":"text-2"},{"id":"text-1"},{"name":"text-1"},"org/chat","a b","$key",3,{}]}"""
        }
        assertTrue(result.ok)
        assertEquals(listOf("org/chat","text-1","text-2"), result.models)
        assertEquals(listOf("a"), ConnectionCheck.parseModels("""{"models":["a"]}"""))
        assertEquals(listOf("b"), ConnectionCheck.parseModels("""["b"]"""))
        assertEquals("https://example.test/models", ConnectionCheck.modelsEndpoint("https://example.test/generate"))
    }

    @Test fun explicitProbeUsesManualIdEvenWhenInventoryUnsupported() {
        val inventory = ConnectionCheck.run(provider, key, false) { _,_,_ -> 404 to "" }
        assertFalse(inventory.ok)
        assertTrue(inventory.models.isEmpty())
        val result = ConnectionCheck.run(provider, key, true) { url, value, post ->
            assertEquals(provider.endpoint, url)
            assertEquals(key,value)
            val json = JSONObject(requireNotNull(post))
            assertEquals(provider.model, json.getString("model"))
            assertTrue(json.getInt("max_tokens") <= 64)
            assertFalse(key in post)
            200 to """{"choices":[{"message":{"content":"ok"}}]}"""
        }
        assertTrue(result.ok)
    }

    @Test fun authRedirectThrottlingAndMalformedResponsesNeverEchoTheBody() {
        for (test in listOf(true, false)) {
            for (status in listOf(200, 301, 401, 403, 429, 500)) {
                val result = ConnectionCheck.run(provider, key, test) { _,_,_ -> status to "error $key" }
                assertFalse(result.ok)
                assertFalse(key in result.json().toString())
            }
            val timeout = ConnectionCheck.run(provider, key, test) { _,_,_ -> throw SocketTimeoutException() }
            assertFalse(timeout.ok)
            assertTrue("超时" in timeout.message)
        }
    }

    @Test fun savedKeyNeverFollowsPhoneToAnotherEndpointAndRevealNeedsConsent() {
        var reads = 0
        var approve = false
        val phone = PhoneChecks(provider, { reads++; key }, { approve && it == "002345" }) { _,k,probe ->
            assertEquals(key, k)
            CheckResult(true, if (probe) "probe" else "list")
        }
        val other = Provider.create("自定义", "https://example.test/other/v1", "text-2")
        for (action in listOf("test", "models", "reveal")) {
            assertThrows(IllegalArgumentException::class.java) { phone.execute(action, other, "002345","") }
        }
        assertFalse(phone.execute("reveal", provider, "002345","").getBoolean("ok"))
        assertEquals(0,reads)
        assertEquals("probe",phone.execute("test", provider, "002345","").getString("message"))
        assertFalse(key in phone.execute("models", provider, "002345","").toString())
        approve = true
        assertEquals(key,phone.execute("reveal", provider, "002345","").getString("value"))
        assertEquals(3, reads)
    }
}
