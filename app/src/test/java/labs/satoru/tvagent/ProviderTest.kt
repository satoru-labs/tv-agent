package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class ProviderTest {
    private fun profile(url: String) = Provider.create("测试模型", url, "org/large-v1")
    @Test fun customProvidersDispatchToTheEnteredEndpointAndModel() {
        val p = profile("https://Example.test:8456/ai/v1/")
        assertEquals("https://example.test:8456/ai/v1/chat/completions", p.endpoint)
        assertEquals("https://example.test/ai/chat", profile("https://example.test/ai/chat").endpoint)
        assertEquals(p, Provider.fromFields(p.fields()))
        val data = payload(p, "json", "input")
        assertEquals(p.model, data.getString("model"))
        assertFalse(data.has("thinking") || data.has("do_sample"))
        assertTrue(p.accepts("plain-token-1234"))
    }
    @Test fun credentialsFollowExactEndpointNotNameOrModel() {
        val p = profile("https://example.test/v1")
        assertEquals(p.storageId, Provider.create("更名", p.endpoint, "small").storageId)
        assertNotEquals(p.storageId, profile("https://example.test/v2").storageId)
        assertNotEquals(p.storageId, profile("https://other.test/v1").storageId)
        assertEquals("zhipu", Provider.ZHIPU.storageId)
        assertEquals("settings-deepseek", Provider.DEEPSEEK.storageId)
    }
    @Test fun malformedInsecureOrAmbiguousInputsRejected() {
        for (bad in listOf("", "http://example.test", "https://example.test?key=secret",
            "https://test@example.test", "https://example.test/#fragment", "https://host:65536/v1",
            "https://host/a/../b", "https://host/%2e", "https://host/a\nb")) {
            assertThrows(IllegalArgumentException::class.java) { profile(bad) }
        }
        assertThrows(IllegalArgumentException::class.java) { Provider.create("", "https://host", "m") }
        assertThrows(IllegalArgumentException::class.java) { Provider.create("n", "https://host", "missing model") }
    }
}
