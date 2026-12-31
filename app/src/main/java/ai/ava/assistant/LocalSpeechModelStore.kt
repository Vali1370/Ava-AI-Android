package ai.ava.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Pinned, downloadable Persian ASR assets.
 * The model is Apache-2.0; assets are stored in app-private storage.
 */
object LocalSpeechModelStore {
    const val MODEL_SIZE_HINT_BYTES = 117L * 1024L * 1024L
    const val MODEL_SHA256 = "ec66d191f1eee10a1cc4b58ce5d2d328e160193975e118139e4600102550255b"

    private const val REVISION = "c542ce3"
    private const val BASE_URL =
        "https://huggingface.co/Reza2kn/Shenava-Rizeh-v1.0-sherpa-onnx/resolve/$REVISION/"
    private const val MODEL_NAME = "model.onnx"
    private const val TOKENS_NAME = "tokens.txt"

    fun directory(context: Context) = File(context.filesDir, "models/shenava-rizeh-v1")
    fun modelFile(context: Context) = File(directory(context), MODEL_NAME)
    fun tokensFile(context: Context) = File(directory(context), TOKENS_NAME)

    suspend fun isInstalledAndValid(context: Context): Boolean = withContext(Dispatchers.IO) {
        val model = modelFile(context)
        val tokens = tokensFile(context)
        model.isFile && model.length() > 100L * 1024L * 1024L &&
            sha256(model) == MODEL_SHA256 && validTokens(tokens)
    }

    suspend fun download(
        context: Context,
        onProgress: (stage: String, downloaded: Long, total: Long) -> Unit = { _, _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val dir = directory(context)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IllegalStateException("ساخت پوشه مدل تشخیص گفتار ناموفق بود.")
        }

        val model = modelFile(context)
        if (!model.isFile || sha256(model) != MODEL_SHA256) {
            downloadResumable(
                url = BASE_URL + MODEL_NAME,
                destination = model,
                expectedSha256 = MODEL_SHA256
            ) { bytes, total ->
                withContext(Dispatchers.Main.immediate) {
                    onProgress("مدل گفتار", bytes, total)
                }
            }
        }

        val tokens = tokensFile(context)
        if (!validTokens(tokens)) {
            val part = File(dir, "$TOKENS_NAME.part")
            part.delete()
            val connection = (URL(BASE_URL + TOKENS_NAME).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "AvaAI-Android")
            }
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("دریافت واژگان مدل گفتار ناموفق بود.")
                }
                val total = connection.contentLengthLong
                var received = 0L
                connection.inputStream.buffered().use { input ->
                    FileOutputStream(part).buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            received += count
                        }
                        output.flush()
                    }
                }
                if (total > 0L && received != total) {
                    throw IllegalStateException("فایل واژگان مدل ناقص دریافت شد.")
                }
                if (!validTokens(part)) {
                    throw IllegalStateException("فایل واژگان مدل با نسخه مورد انتظار مطابقت ندارد.")
                }
                if (tokens.exists() && !tokens.delete()) {
                    throw IllegalStateException("جایگزینی فایل واژگان ناموفق بود.")
                }
                if (!part.renameTo(tokens)) {
                    throw IllegalStateException("ثبت فایل واژگان ناموفق بود.")
                }
            } finally {
                connection.disconnect()
            }
        }

        if (!isInstalledAndValid(context)) {
            throw IllegalStateException("اعتبارسنجی نهایی مدل تشخیص گفتار ناموفق بود.")
        }
    }

    private suspend fun downloadResumable(
        url: String,
        destination: File,
        expectedSha256: String,
        onProgress: suspend (Long, Long) -> Unit
    ) {
        val part = File(destination.parentFile, destination.name + ".part")
        if (part.length() > 140L * 1024L * 1024L) part.delete()

        val existing = if (part.isFile) part.length() else 0L
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AvaAI-Android")
            if (existing > 0L) setRequestProperty("Range", "bytes=$existing-")
        }

        try {
            val code = connection.responseCode
            val append = when (code) {
                HttpURLConnection.HTTP_PARTIAL -> {
                    val range = connection.getHeaderField("Content-Range")
                        ?: throw IllegalStateException("سرور محدوده ادامه دانلود را اعلام نکرد.")
                    val match = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(range)
                        ?: throw IllegalStateException("پاسخ ادامه دانلود معتبر نیست.")
                    if (match.groupValues[1].toLong() != existing) {
                        throw IllegalStateException("محدوده ادامه دانلود با فایل موقت هماهنگ نیست.")
                    }
                    true
                }
                HttpURLConnection.HTTP_OK -> {
                    if (part.exists() && !part.delete()) {
                        throw IllegalStateException("شروع دوباره دانلود مدل ناموفق بود.")
                    }
                    false
                }
                else -> throw IllegalStateException("دانلود مدل گفتار ناموفق بود؛ HTTP $code")
            }

            val total = if (code == HttpURLConnection.HTTP_PARTIAL) {
                Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(
                    connection.getHeaderField("Content-Range").orEmpty()
                )?.groupValues?.get(3)?.toLongOrNull() ?: -1L
            } else {
                connection.contentLengthLong
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var received = if (append) existing else 0L
            if (append) {
                part.inputStream().buffered().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
            }

            connection.inputStream.buffered().use { input ->
                FileOutputStream(part, append).buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var lastReport = received
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        received += count
                        if (received - lastReport >= 1024L * 1024L) {
                            lastReport = received
                            onProgress(received, total)
                        }
                    }
                    output.flush()
                }
            }

            if (total > 0L && received != total) {
                throw IllegalStateException("دانلود مدل گفتار کامل نشد؛ دفعه بعد از ادامه فایل استفاده می‌شود.")
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(expectedSha256, ignoreCase = true)) {
                part.delete()
                throw IllegalStateException("SHA-256 مدل گفتار تأیید نشد؛ فایل حذف شد.")
            }
            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("جایگزینی مدل گفتار قبلی ناموفق بود.")
            }
            if (!part.renameTo(destination)) {
                throw IllegalStateException("ثبت نهایی مدل گفتار ناموفق بود.")
            }
            onProgress(received, total)
        } finally {
            connection.disconnect()
        }
    }

    private fun validTokens(file: File): Boolean {
        if (!file.isFile || file.length() !in 10_000L..20_000L) return false
        return runCatching {
            file.useLines { lines ->
                val list = lines.toList()
                list.firstOrNull()?.trim() == "<unk> 0" &&
                    list.any { it.trim() == "<blk> 1024" }
            }
        }.getOrDefault(false)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
