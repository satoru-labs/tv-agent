package labs.satoru.tvagent

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One sealed file and Keystore alias per endpoint. Profile metadata contains no key. */
internal object ModelKey {
    private const val STORE = "AndroidKeyStore"
    private const val AES = "AES/GCM/NoPadding"

    private fun key(provider: Provider, create: Boolean): SecretKey {
        val alias = "agent." + provider.storageId
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    private fun sealed(dir: File, provider: Provider) = AtomicFile(File(dir, provider.storageId + ".enc"))
    private fun selection(dir: File) = AtomicFile(File(dir, "provider"))
    private fun write(file: AtomicFile, data: ByteArray) {
        val out = file.startWrite()
        try {
            out.write(data)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    // First record is active. Older releases wrote a single ID and separate sealed keys.
    @Synchronized fun profiles(dir: File): List<Provider> {
        val selected = selection(dir)
        val text = if (selected.baseFile.isFile) String(selected.readFully(), Charsets.UTF_8) else "zhipu"
        val result = when (text) {
            "zhipu" -> listOf(Provider.ZHIPU)
            "deepseek" -> listOf(Provider.DEEPSEEK)
            else -> JSONArray(text).let { rows ->
                List(rows.length()) { Provider.fromFields(rows.getJSONArray(it)) }
            }
        }
        val legacy = listOf(Provider.ZHIPU, Provider.DEEPSEEK).filter { configured(dir, it) }
        return (result + legacy).distinctBy { it.endpoint }
    }

    @Synchronized fun active(dir: File): Provider = profiles(dir).first()

    @Synchronized fun configured(dir: File, provider: Provider? = null): Boolean = runCatching {
        val p = provider ?: active(dir)
        sealed(dir, p).baseFile.isFile || (p.endpoint == Provider.ZHIPU.endpoint && File(dir, "zhipu.pending").isFile)
    }.getOrDefault(false)

    private fun store(dir: File, provider: Provider, value: String) {
        require(provider.accepts(value))
        val bytes = value.toByteArray(Charsets.US_ASCII)
        try {
            val cipher = Cipher.getInstance(AES)
            cipher.init(Cipher.ENCRYPT_MODE, key(provider, true))
            write(sealed(dir, provider), cipher.iv + cipher.doFinal(bytes))
        } finally { bytes.fill(0) }
    }

    @Synchronized fun save(dir: File, provider: Provider, replacement: String) {
        val others = profiles(dir).filter { it.endpoint != provider.endpoint && configured(dir, it) }
        if (replacement.isNotEmpty()) {
            store(dir, provider, replacement)
            if (provider.endpoint == Provider.ZHIPU.endpoint) discardPending(dir)
        } else check(read(dir, provider) != null)
        val rows = JSONArray().put(provider.fields())
        others.forEach { rows.put(it.fields()) }
        write(selection(dir), rows.toString().toByteArray(Charsets.UTF_8))
    }

    private fun discardPending(dir: File) {
        val pending = File(dir, "zhipu.pending")
        if (pending.exists()) check(pending.delete())
    }

    @Synchronized fun clear(dir: File, provider: Provider) {
        if (provider.endpoint == Provider.ZHIPU.endpoint) discardPending(dir)
        val file = sealed(dir, provider)
        file.delete()
        check(!file.baseFile.exists())
        KeyStore.getInstance(STORE).apply {
            load(null)
            deleteEntry("agent." + provider.storageId)
        }
    }

    @Synchronized fun read(dir: File, provider: Provider = active(dir)): String? {
        val pending = File(dir, "zhipu.pending")
        if (provider.endpoint == Provider.ZHIPU.endpoint && pending.isFile) {
            val bytes = pending.readBytes()
            try {
                store(dir, provider, String(bytes, Charsets.US_ASCII))
                discardPending(dir)
            } finally { bytes.fill(0) }
        }
        val file = sealed(dir, provider)
        if (!file.baseFile.exists()) return null
        val data = file.readFully()
        val cipher = Cipher.getInstance(AES)
        cipher.init(Cipher.DECRYPT_MODE, key(provider, false), GCMParameterSpec(128, data, 0, 12))
        val plain = cipher.doFinal(data, 12, data.size - 12)
        return try { String(plain, Charsets.US_ASCII) } finally { plain.fill(0) }
    }
}
