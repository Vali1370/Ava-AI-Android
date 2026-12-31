package ai.ava.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Download-only-once female Persian tiny-ava v2 models, pinned to immutable upstream revisions. */
object TinyAvaFemaleModelStore {
    private const val TINY_REV = "d1064f5a0b57a04b6d540588e0824e6ce259a7ab"
    private const val G2P_REV = "188fd27c7df8a3672f06ccc172885916256b87e6"
    private const val TTS_SHA = "ee49d4f51882cd7acbcd28ce7ace570e47897018d03db410b6b883bcc818bed2"
    private val assets = listOf(
        Triple("tiny-ava-v2.onnx", "https://huggingface.co/mehdi-hf/tiny-ava/resolve/$TINY_REV/onnx/tiny-ava-v2.onnx", 36_034_045L),
        Triple("g2p_encoder.onnx", "https://raw.githubusercontent.com/mallah yari/tiny-ava/$G2P_REV/android-app/app/src/main/assets/models/g2p_encoder.onnx".replace("mallah yari","mallahyari"), 3_459_754L),
        Triple("g2p_decoder.onnx", "https://raw.githubusercontent.com/mallah yari/tiny-ava/$G2P_REV/android-app/app/src/main/assets/models/g2p_decoder.onnx".replace("mallah yari","mallahyari"), 5_305_604L)
    )
    fun directory(context: Context) = File(context.filesDir, "models/tiny-ava-female-v2")
    fun file(context: Context, name: String) = File(directory(context), name)
    fun isInstalled(context: Context): Boolean =
        assets.all { (name, _, size) -> file(context, name).isFile && file(context, name).length() == size } &&
            sha256(file(context, "tiny-ava-v2.onnx")) == TTS_SHA

    suspend fun download(context: Context, progress: (Long, Long) -> Unit = { _, _ -> }) = withContext(Dispatchers.IO) {
        val dir = directory(context)
        check(dir.exists() || dir.mkdirs()) { "ساخت پوشهٔ مدل صدای زنانه ناموفق بود." }
        val total = assets.sumOf { it.third }
        var done = 0L
        for ((name, url, expectedSize) in assets) {
            val target = file(context, name)
            if (target.isFile && target.length() == expectedSize &&
                (name != "tiny-ava-v2.onnx" || sha256(target) == TTS_SHA)) {
                done += expectedSize
                continue
            }
            val part = File(dir, "$name.part")
            part.delete()
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000; readTimeout = 90_000; instanceFollowRedirects = true
                setRequestProperty("User-Agent", "AvaAI-Android")
            }
            try {
                check(connection.responseCode == HttpURLConnection.HTTP_OK) { "دانلود $name ناموفق بود: HTTP ${connection.responseCode}" }
                var received = 0L
                connection.inputStream.buffered().use { input ->
                    FileOutputStream(part).buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer); if (count < 0) break
                            output.write(buffer, 0, count); received += count
                            withContext(Dispatchers.Main.immediate) { progress(done + received, total) }
                        }
                    }
                }
                check(received == expectedSize) { "حجم فایل $name با نسخهٔ معتبر مطابقت ندارد." }
                if (name == "tiny-ava-v2.onnx") check(sha256(part) == TTS_SHA) { "SHA-256 مدل صدای زنانه معتبر نیست." }
                check(!target.exists() || target.delete())
                check(part.renameTo(target)) { "ثبت فایل $name ناموفق بود." }
                done += received
            } finally {
                connection.disconnect(); part.delete()
            }
        }
        check(isInstalled(context)) { "اعتبارسنجی مدل صدای زنانه ناموفق بود." }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}