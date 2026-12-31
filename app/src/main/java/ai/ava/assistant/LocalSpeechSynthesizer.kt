package ai.ava.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** CPU-only Persian VITS synthesis. Text is phonemized locally before inference. */
object LocalSpeechSynthesizer {
    suspend fun speak(context: Context, text: String) = withContext(Dispatchers.IO) {
        require(text.isNotBlank()) { "متنی برای خواندن وجود ندارد." }
        require(text.length <= 700) { "برای خواندن صوتی، متن را به ۷۰۰ نویسه یا کمتر محدود کن." }
        val selectedVoice = context.getSharedPreferences("ava_tts_preferences", Context.MODE_PRIVATE)
            .getString("voice", "gyro") ?: "gyro"
        if (selectedVoice == "parisa" || selectedVoice == "mana") {
            val voiceId = if (selectedVoice == "mana") 2L else 0L
            check(TinyAvaFemaleModelStore.isInstalled(context)) {
                "مدل صدای زنانه دانلود نشده است؛ از پنل خروجی صوتی آن را دریافت کن."
            }
            TinyAvaFemaleSpeechSynthesizer.speak(context, text, voiceId)
            return@withContext
        }
        check(LocalTtsModelStore.isInstalledAndValid(context)) {
            "مدل صدای فارسی هنوز نصب نشده یا اعتبار آن تأیید نمی‌شود."
        }

        // The phone has limited RAM: do not keep the 1.7B LLM resident beside TTS.
        LocalChatEngine.release()
        piperPhonemizeInitialize(context)

        val model = LocalTtsModelStore.modelFile(context)
        val tokens = LocalTtsModelStore.tokensFile(context)
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = model.absolutePath,
                    tokens = tokens.absolutePath,
                    noiseScale = 0.667f,
                    noiseScaleW = 0.8f,
                    lengthScale = 1.0f
                ),
                numThreads = 2,
                debug = false,
                provider = "cpu"
            )
        )
        val tts = OfflineTts(config = config)
        try {
            val language = tts.lang().ifBlank { "fa" }
            val phonemeResult = piperPhonemizeText(text.trim(), language)
                ?: throw IllegalStateException("تبدیل متن فارسی به واج ناموفق بود.")
            val phonemes = try {
                Array(phonemeResult.numSentences) { index -> phonemeResult.getPhonemes(index) }
            } finally {
                phonemeResult.close()
            }
            check(phonemes.isNotEmpty()) { "برای متن ورودی واجی تولید نشد." }

            val generated = tts.generateWithConfig(
                text = "",
                config = GenerationConfig(phonemeCodepoints = phonemes)
            )
            check(generated.samples.isNotEmpty() && generated.sampleRate > 0) {
                "مدل صدای فارسی خروجی صوتی تولید نکرد."
            }
            playSamples(generated.samples, generated.sampleRate)
        } finally {
            tts.release()
        }
    }

    private fun playSamples(samples: FloatArray, sampleRate: Int) {
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )
        check(minBuffer > 0) { "پخش صدای PCM روی این دستگاه در دسترس نیست." }
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .build()
            )
            .setBufferSizeInBytes(max(minBuffer, 16_384))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            check(track.state == AudioTrack.STATE_INITIALIZED) {
                "راه‌اندازی خروجی صوتی ناموفق بود."
            }
            track.play()
            var offset = 0
            while (offset < samples.size) {
                val count = track.write(
                    samples,
                    offset,
                    minOf(4_096, samples.size - offset),
                    AudioTrack.WRITE_BLOCKING
                )
                check(count > 0) { "پخش صدای آوا متوقف شد: $count" }
                offset += count
            }
            track.stop()
        } finally {
            track.release()
        }
    }
}
