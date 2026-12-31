package ai.ava.assistant

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** CPU-only, fully local Persian speech recognition using the pinned Shenava Rizeh CTC model. */
object LocalSpeechRecognizer {
    suspend fun transcribe(context: Context, samples: FloatArray): String = withContext(Dispatchers.Default) {
        require(samples.isNotEmpty()) { "صدایی برای تشخیص دریافت نشد." }
        val model = LocalSpeechModelStore.modelFile(context)
        val tokens = LocalSpeechModelStore.tokensFile(context)
        check(model.isFile && tokens.isFile) { "مدل تشخیص گفتار هنوز دانلود نشده است." }

        val modelConfig = OfflineModelConfig(
            nemo = OfflineNemoEncDecCtcModelConfig(model = model.absolutePath),
            tokens = tokens.absolutePath,
            numThreads = 2,
            debug = false,
            provider = "cpu",
            modelType = "nemo_ctc"
        )
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16_000, featureDim = 80),
            modelConfig = modelConfig
        )
        val recognizer = OfflineRecognizer(config = config)
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, sampleRate = 16_000)
            recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
            recognizer.release()
        }
    }
}
