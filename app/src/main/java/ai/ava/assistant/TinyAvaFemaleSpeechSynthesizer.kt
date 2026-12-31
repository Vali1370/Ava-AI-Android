package ai.ava.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.abs

/** Persian-only female voice engine (Parisa/Mana) from tiny-ava v2. CPU, 24 kHz mono. */
object TinyAvaFemaleSpeechSynthesizer {
    private const val SAMPLE_RATE = 24_000
    private const val MAX_G2P_STEPS = 256
    private val synthesisMutex = Mutex()

    suspend fun speak(context: Context, text: String, voiceId: Long) = withContext(Dispatchers.IO) {
        synthesisMutex.withLock {
        require(voiceId == 0L || voiceId == 2L) { "شناسهٔ صدای زنانه معتبر نیست." }
        require(text.isNotBlank() && text.length <= 700) { "متن باید بین ۱ تا ۷۰۰ نویسه باشد." }
        check(TinyAvaFemaleModelStore.isInstalled(context)) { "مدل صدای زنانه هنوز دانلود نشده است." }
        LocalChatEngine.release()
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        var encoder: OrtSession? = null
        var decoder: OrtSession? = null
        var tts: OrtSession? = null
        try {
            val dir = TinyAvaFemaleModelStore.directory(context)
            // Create sessions one by one inside the cleanup scope: if a later model fails
            // to load, earlier native sessions must still be released.
            encoder = env.createSession(FilePath(dir, "g2p_encoder.onnx"), options)
            decoder = env.createSession(FilePath(dir, "g2p_decoder.onnx"), options)
            tts = env.createSession(FilePath(dir, "tiny-ava-v2.onnx"), options)
            val encoderSession = encoder!!
            val decoderSession = decoder!!
            val ttsSession = tts!!
            val sentences = text.replace("\\r", " ").replace("\\n", " ")
                .split(Regex("(?<=[.!؟?…])\\\\s+"))
                .filter { it.isNotBlank() }
            for (sentence in sentences) {
                val audio = synthesizeSentence(env, encoderSession, decoderSession, ttsSession, sentence.trim(), voiceId)
                if (audio.isNotEmpty()) play(audio)
            }
        } catch (error: Exception) {
            Log.e("AvaFemaleTTS", "Female Persian synthesis failed", error)
            throw error
        } finally {
            // ONNX sessions and SessionOptions own native memory. Close all of them,
            // including partially-created sessions after a model-load failure.
            runCatching { tts?.close() }
            runCatching { decoder?.close() }
            runCatching { encoder?.close() }
            runCatching { options.close() }
        }
        }
    }

    private fun FilePath(dir: java.io.File, name: String) = java.io.File(dir, name).absolutePath

    private fun synthesizeSentence(env: OrtEnvironment, encoder: OrtSession, decoder: OrtSession, tts: OrtSession, sentence: String, voiceId: Long): FloatArray {
        val chunks = TinyAvaPhonemeMapper.chunks(sentence)
        val assembled = mutableListOf<Pair<Boolean, Any>>()
        for ((isPunctuation, value) in chunks) {
            if (isPunctuation) assembled += true to value
            else assembled += false to g2p(env, encoder, decoder, value)
        }
        val tokenized = TinyAvaPhonemeMapper.tokenize(assembled) ?: return FloatArray(0)
        val (tokens, stress) = tokenized
        val n = tokens.size.toLong()
        val tTokens = OnnxTensor.createTensor(env, LongBuffer.wrap(tokens), longArrayOf(1L, n))
        val tStress = OnnxTensor.createTensor(env, LongBuffer.wrap(stress), longArrayOf(1L, n))
        val tVoice = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(voiceId)), longArrayOf(1L))
        val tSpeed = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(1.0f)), longArrayOf(1L))
        val tPitch = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(0.0f)), longArrayOf(1L))
        val tRange = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(1.0f)), longArrayOf(1L))
        return try {
            tts.run(mapOf("tokens" to tTokens, "stress" to tStress, "voice" to tVoice, "speed" to tSpeed, "pitch_shift" to tPitch, "pitch_range" to tRange)).use { output ->
                val tensor = output.get("audio").get() as OnnxTensor
                val fb = tensor.floatBuffer
                FloatArray(fb.remaining()).also { fb.get(it) }.also { wave ->
                    var peak = 0f
                    wave.forEach { peak = maxOf(peak, abs(it)) }
                    if (peak > 0.99f) { val scale = 0.99f / peak; for (i in wave.indices) wave[i] *= scale }
                }
            }
        } finally {
            tTokens.close(); tStress.close(); tVoice.close(); tSpeed.close(); tPitch.close(); tRange.close()
        }
    }

    private fun g2p(env: OrtEnvironment, encoder: OrtSession, decoder: OrtSession, text: String): List<List<Pair<String, Int>>> {
        val input = TinyAvaPhonemeMapper.encodeBytes(text)
        val mask = LongArray(input.size) { 1L }
        val inputTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(input), longArrayOf(1L, input.size.toLong()))
        val maskTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(mask), longArrayOf(1L, mask.size.toLong()))
        val encoded = try { encoder.run(mapOf("input_ids" to inputTensor, "attention_mask" to maskTensor)) }
        finally { inputTensor.close() }
        try {
            val hidden = encoded.get("encoder_hidden_states").get() as OnnxTensor
            val generated = mutableListOf(0)
            for (step in 0 until MAX_G2P_STEPS) {
                val decoderIds = LongArray(generated.size) { generated[it].toLong() }
                val decoderTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(decoderIds), longArrayOf(1L, decoderIds.size.toLong()))
                val next = try {
                    decoder.run(mapOf("decoder_input_ids" to decoderTensor, "encoder_hidden_states" to hidden, "encoder_attention_mask" to maskTensor)).use { out ->
                        val logits = out.get("logits").get() as OnnxTensor
                        val vocab = logits.info.shape[2].toInt()
                        val fb = logits.floatBuffer
                        val offset = (generated.size - 1) * vocab
                        var best = 0; var bestValue = Float.NEGATIVE_INFINITY
                        for (i in 0 until vocab) { val v = fb.get(offset + i); if (v > bestValue) { bestValue = v; best = i } }
                        best
                    }
                } finally { decoderTensor.close() }
                if (next == 1) break
                generated += next
            }
            return TinyAvaPhonemeMapper.words(TinyAvaPhonemeMapper.decodeBytes(generated.drop(1)))
        } finally { encoded.close(); maskTensor.close() }
    }

    private fun play(samples: FloatArray) {
        val minimum = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        check(minimum > 0) { "خروجی صوتی PCM در دسترس نیست." }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
            .setBufferSizeInBytes(maxOf(minimum, 16_384)).setTransferMode(AudioTrack.MODE_STREAM).build()
        try {
            check(track.state == AudioTrack.STATE_INITIALIZED)
            track.play()
            var offset = 0
            while (offset < samples.size) {
                val count = track.write(samples, offset, minOf(4096, samples.size - offset), AudioTrack.WRITE_BLOCKING)
                check(count > 0) { "پخش صدای زنانه متوقف شد." }
                offset += count
            }
            track.stop()
        } finally { track.release() }
    }
}