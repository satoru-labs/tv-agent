package labs.satoru.tvagent

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.OfflineDolphinModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineZipformerCtcModelConfig
import org.json.JSONObject

/** Adapters describe the sherpa input layout. The build chooses the checkpoint and padding. */
internal class SpeechModel(private val adapter: String, paddingMs: Int, val preload: Boolean) {
    val edgeSamples = RATE * paddingMs / 1000

    fun config(): OfflineModelConfig {
        val config = OfflineModelConfig(numThreads = 3, provider = "cpu", debug = false)
        when (adapter) {
            "zipformer-ctc" -> {
                config.zipformerCtc = OfflineZipformerCtcModelConfig(model = "speech/model.onnx")
                config.tokens = "speech/tokens.txt"
            }
            "dolphin-ctc" -> {
                config.dolphin = OfflineDolphinModelConfig(model = "speech/model.onnx")
                config.tokens = "speech/tokens.txt"
            }
            "qwen3-asr" -> config.qwen3Asr = OfflineQwen3AsrModelConfig(
                convFrontend = "speech/conv_frontend.onnx",
                encoder = "speech/encoder.onnx",
                decoder = "speech/decoder.onnx",
                tokenizer = "speech/tokenizer"
            )
            else -> error("Unsupported speech adapter")
        }
        return config
    }

    companion object {
        fun read(assets: AssetManager): SpeechModel {
            val json = assets.open("speech/profile.json").bufferedReader().use { JSONObject(it.readText()) }
            return SpeechModel(json.getString("adapter"), json.getInt("paddingMs"), json.getBoolean("preload"))
        }
    }
}
