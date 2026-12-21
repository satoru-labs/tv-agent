package labs.satoru.tvagent

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class CheckResult(val ok: Boolean, val message: String, val models: List<String> = emptyList()) {
    fun json(): JSONObject = JSONObject().put("ok", ok).put("message", message).put("models", JSONArray(models))
}

/** The inventory request is read-only. Only the explicit test sends a model prompt. */
internal object ConnectionCheck {
    private const val LIMIT = 1024 * 1024
    fun modelsEndpoint(endpoint: String): String {
        val suffix = "/chat/completions"
        return if (endpoint.endsWith(suffix)) endpoint.removeSuffix(suffix) + "/models"
            else endpoint.substringBeforeLast('/') + "/models"
    }

    fun parseModels(body: String): List<String> {
        val root = JSONTokener(body).nextValue()
        val rows = when (root) {
            is JSONArray -> root
            is JSONObject -> root.optJSONArray("data") ?: root.optJSONArray("models")
            else -> null
        } ?: return emptyList()
        val models = sortedSetOf<String>()
        for (i in 0 until rows.length()) {
            val item = rows.opt(i)
            val id = when (item) {
                is String -> item
                is JSONObject -> (item.opt("id") ?: item.opt("name")) as? String
                else -> null
            }?.trim() ?: continue
            if (Provider.validModel(id)) models.add(id)
        }
        return models.toList()
    }

    fun run(provider: Provider, key: String, test: Boolean,
            transport: (String, String, String?) -> Pair<Int, String> = ::exchange): CheckResult {
        require(provider.accepts(key))
        return try {
            val endpoint = if (test) provider.endpoint else modelsEndpoint(provider.endpoint)
            val request = if (test) payload(provider, "Reply in JSON only.", """Return {"ok":true}""")
                .put("max_tokens", 64).toString() else null
            val (status, body) = transport(endpoint, key, request)
            when {
                status == 401 || status == 403 -> CheckResult(false, "鉴权失败，请检查 API Key 或权限（$status）")
                status == 429 -> CheckResult(false, "服务限流或额度不足，请稍后重试")
                status in 300..399 -> CheckResult(false, "接口要求跳转，请填写最终 HTTPS 地址")
                status !in 200..299 && test -> CheckResult(false, "模型测试失败（$status），请检查接口和模型")
                status !in 200..299 -> CheckResult(false, "未提供模型列表（$status），可手动输入")
                test -> {
                    val value = JSONObject(body).optJSONArray("choices")?.optJSONObject(0)
                        ?.optJSONObject("message")?.opt("content")
                    if (value is String && value.isNotBlank()) CheckResult(true, "连接成功，模型已回复")
                    else CheckResult(false, "已连接，但未收到有效的模型回复")
                }
                else -> {
                    val models = parseModels(body).filterNot { key.length >= 8 && key in it }
                    if (models.isEmpty()) CheckResult(false, "列表为空，可手动输入模型名称")
                    else CheckResult(true, "已获取 " + models.size + " 个模型，可选择或手动输入", models)
                }
            }
        } catch (_: SocketTimeoutException) {
            CheckResult(false, "连接超时，请稍后重试")
        } catch (_: IOException) {
            CheckResult(false, "连接失败，请检查网络、接口地址或证书")
        } catch (_: Exception) {
            CheckResult(false, if (test) "模型响应格式不兼容" else "无法读取列表，可手动输入模型名称")
        }
    }

    private fun exchange(url: String, key: String, post: String?): Pair<Int, String> {
        val conn = URL(url).openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.connectTimeout = 4500
            conn.readTimeout = if (post == null) 6000 else 12000
            conn.requestMethod = if (post == null) "GET" else "POST"
            conn.setRequestProperty("Authorization", "Bearer " + key)
            conn.setRequestProperty("Accept", "application/json")
            if (post != null) {
                val bytes = post.toByteArray()
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            val status = conn.responseCode
            if (status !in 200..299) return status to ""
            val output = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(output.size() + n <= LIMIT)
                    output.write(buffer, 0, n)
                }
            }
            return status to output.toString("UTF-8")
        } finally { conn.disconnect() }
    }
}

/** A phone may reuse the paired endpoint's key, but never carry it to a different endpoint. */
internal class PhoneChecks(
    private val bound: Provider?,
    private val read: (Provider) -> String?,
    private val approve: (String) -> Boolean,
    private val check: (Provider, String, Boolean) -> CheckResult = { p,k,test -> ConnectionCheck.run(p,k,test) }
) {
    fun canReuse(provider: Provider) = provider.endpoint == bound?.endpoint

    fun execute(op: String, provider: Provider, code: String, supplied: String): JSONObject {
        if (op == "reveal") {
            require(supplied.isEmpty() && canReuse(provider))
            if (!approve(code)) return CheckResult(false, "电视未授权显示密钥").json()
            val key = requireNotNull(read(provider))
            return JSONObject().put("ok", true).put("value", key)
        }
        require(op == "models" || op == "test")
        val key = supplied.ifEmpty {
            require(canReuse(provider))
            requireNotNull(read(provider))
        }
        return check(provider, key, op == "test").json()
    }
}
