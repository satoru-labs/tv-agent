package labs.satoru.tvagent

import org.json.JSONArray
import java.net.URI
import java.security.MessageDigest

/** The exact HTTPS endpoint is the credential boundary. Names are only display labels. */
internal class Provider private constructor(val title: String, val endpoint: String, val model: String) {
    val storageId: String get() = when (endpoint) {
        GLM_URL -> "zhipu"
        DS_URL -> "settings-deepseek"
        else -> "custom-" + MessageDigest.getInstance("SHA-256").digest(endpoint.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
    val host: String get() = URI(endpoint).rawAuthority
    fun accepts(value: String) = value.length in 1..512 && value.all { it.code in 33..126 }
    fun fields() = JSONArray().put(title).put(endpoint).put(model)
    override fun equals(other: Any?) = other is Provider &&
        other.title == title && other.endpoint == endpoint && other.model == model
    override fun hashCode() = listOf(title, endpoint, model).hashCode()

    companion object {
        // Keep the old records addressable during upgrades. These are not a provider allowlist.
        private const val GLM_URL = "https://open.bigmodel.cn/api/paas/v4/chat/completions"
        private const val DS_URL = "https://api.deepseek.com/chat/completions"
        val ZHIPU = Provider("智谱", GLM_URL, "glm-4-flash-250414")
        val DEEPSEEK = Provider("DeepSeek", DS_URL, "deepseek-flash")
        private val hidden = Regex("""[\p{C}]""")
        private val base = Regex("""(?:.*/)?v[0-9]+(?:[.][0-9]+)?""", RegexOption.IGNORE_CASE)

        fun validModel(id: String) = id.length in 1..160 && !hidden.containsMatchIn(id) && id.none(Char::isWhitespace)

        fun create(name: String, connection: String, modelId: String): Provider {
            val title = name.trim()
            require(title.length in 1..40 && !hidden.containsMatchIn(title)) { "请填写提供商名称（最多 40 字）" }
            val model = modelId.trim()
            require(validModel(model)) {
                "请填写准确的模型名称，不能含空格" }
            val input = connection.trim()
            val uri = runCatching { URI(input).parseServerAuthority() }.getOrNull()
            require(input.length <= 512 && input.all { it.code in 33..126 } &&
                uri != null && uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
                uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
                (uri.port == -1 || uri.port in 1..65535) && !uri.rawAuthority.endsWith(':') &&
                uri.normalize().rawPath == uri.rawPath && '%' !in uri.rawPath) {
                "请填写 HTTPS 接口地址，不含账号、参数或片段" }
            val path = uri.rawPath.trimEnd('/')
            val suffix = if (path.isEmpty() || base.matches(path)) "/chat/completions" else ""
            val endpoint = "https://" + uri.rawAuthority.lowercase() + path + suffix
            require(endpoint.length <= 512) { "接口地址过长" }
            return Provider(title, endpoint, model)
        }

        fun fromFields(fields: JSONArray): Provider {
            require(fields.length() == 3 && (0..2).all { fields.opt(it) is String })
            return create(fields.getString(0), fields.getString(1), fields.getString(2))
        }
    }
}
