package labs.satoru.tvagent

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Proxy
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Send task text only to the selected provider. No redirects or fallback. */
internal class Assistant(private val dir: File, private val guard: () -> Unit = {}) : Model {
    private val provider = ModelKey.active(dir)
    private class Busy(val code: Int, val retryAfter: String?) : Exception()

    override fun complete(system: String, data: String): String {
        if (ModelKey.active(dir) != provider) throw Halt("提供商已更改，请重试")
        val key = try { ModelKey.read(dir, provider) } catch (_: Exception) { throw Halt("请重新配置模型密钥") }
            ?: throw Halt("请到设置中心配置" + provider.title + "密钥")
        return request(key, payload(provider, system, data)).let { reply ->
            val choice = reply.getJSONArray("choices").getJSONObject(0)
            if (choice.optString("finish_reason") != "stop") throw Halt("模型回复不完整")
            choice.getJSONObject("message").getString("content")
        }
    }

    private fun request(key: String, json: JSONObject): JSONObject {
        var attempt = 0
        while (true) {
            guard()
            try {
                return post(key, json)
            } catch (e: Busy) {
                val delay = retryMillis(e.code, attempt++, e.retryAfter)
                    ?: throw Halt("${provider.title}繁忙或已达限额，请稍后再试")
                Thread.sleep(delay)
            }
        }
    }

    private fun post(key: String, request: JSONObject): JSONObject {
        val bytes = request.toString().toByteArray()
        val connection = URL(provider.endpoint)
            .openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 4500
            connection.readTimeout = 12000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer " + key)
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            Log.i(TAG, "provider status=$status")
            if (status == 429) {
                val code = runCatching {
                    connection.errorStream.bufferedReader().use {
                        val buffer = CharArray(2048)
                        JSONObject(String(buffer, 0, it.read(buffer))).getJSONObject("error").getInt("code")
                    }
                }.getOrDefault(0)
                Log.i(TAG, "provider busy code=$code")
                throw Busy(code, connection.getHeaderField("Retry-After"))
            }
            if (status != 200) throw Halt(when (status) {
                401, 403 -> "请检查${provider.title}密钥或模型权限"
                else -> "${provider.title}请求失败（$status）"
            })
            val output = ByteArrayOutputStream()
            connection.inputStream.use {
                val buffer = ByteArray(4096)
                while (true) {
                    val n = it.read(buffer)
                    if (n < 0) break
                    if (output.size() + n > 65536) throw Halt("响应过长")
                    output.write(buffer, 0, n)
                }
            }
            return JSONObject(output.toString("UTF-8"))
        } catch (e: Busy) {
            throw e
        } catch (e: Halt) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "model unavailable " + e.javaClass.simpleName)
            throw Halt("请检查${provider.title}连接")
        } finally {
            connection.disconnect()
        }
    }
}

/** Retry only transient inference failures, never a device action or a quota denial. */
internal fun retryMillis(code: Int, attempt: Int, retryAfter: String?): Long? {
    if (code !in setOf(1302, 1305) || attempt !in 0..1) return null
    val seconds = if (retryAfter == null) 0 else retryAfter.toIntOrNull()?.takeIf { it in 0..8 } ?: return null
    return maxOf(seconds * 1000L, if (attempt == 0) 2200L else 4500L)
}

internal fun payload(provider: Provider, system: String, data: String): JSONObject {
    fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)
    val json = JSONObject()
        .put("model", provider.model)
        .put("messages", JSONArray().put(message("system", system)).put(message("user", data)))
        .put("max_tokens", 256).put("stream", false)
        .put("response_format", JSONObject().put("type", "json_object"))
    when (provider.endpoint to provider.model) {
        Provider.ZHIPU.endpoint to Provider.ZHIPU.model -> json.put("do_sample", false)
        Provider.DEEPSEEK.endpoint to Provider.DEEPSEEK.model ->
            json.put("thinking", JSONObject().put("type", "disabled")).put("temperature", 0)
    }
    return json
}
