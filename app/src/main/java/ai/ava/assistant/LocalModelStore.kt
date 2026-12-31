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
 * Downloads and verifies the first local chat model.
 *
 * Model files are stored privately and verified before they are used by LocalChatEngine.
 */
object LocalModelStore {
    const val MODEL_ID = "qwen3-1.7b-q4_k_m"
    const val MODEL_FILE_NAME = "Qwen3-1.7B-Q4_K_M.gguf"
    const val MODEL_SIZE_BYTES = 1_280_000_000L
    const val MODEL_SHA256 = "d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5"

    private const val MODEL_URL =
        "https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf"

    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 60_000

    fun modelFile(context: Context): File =
        File(File(context.filesDir, "models"), MODEL_FILE_NAME)

    suspend fun isInstalledAndValid(context: Context): Boolean = withContext(Dispatchers.IO) {
        val file = modelFile(context)
        file.isFile && file.length() > 0L && sha256(file) == MODEL_SHA256
    }

    /**
     * Downloads to a temporary file, verifies SHA-256, then atomically renames it.
     * The callback receives (downloadedBytes, totalBytes) on the main thread; totalBytes may be -1.
     */
    suspend fun download(
        context: Context,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        val destination = modelFile(context)
        if (destination.isFile && destination.length() > 0L &&
            sha256(destination) == MODEL_SHA256
        ) {
            return@withContext destination
        }

        val directory = destination.parentFile
            ?: throw IllegalStateException("مسیر ذخیره‌سازی مدل در دسترس نیست.")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("ساخت پوشه مدل ناموفق بود.")
        }

        val temporary = File(directory, "$MODEL_FILE_NAME.part")
        if (temporary.exists() && !temporary.delete()) {
            throw IllegalStateException("پاک‌کردن دانلود ناقص قبلی ناموفق بود.")
        }

        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AvaAI-Android")
        }

        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw IllegalStateException("دانلود مدل ناموفق بود؛ کد HTTP: $responseCode")
            }

            val totalBytes = connection.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var downloadedBytes = 0L
            var lastReportedBytes = 0L
            val progressIntervalBytes = 1024L * 1024L

            connection.inputStream.buffered().use { input ->
                FileOutputStream(temporary).buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        downloadedBytes += count
                        // Throttle UI updates to avoid a main-thread context switch per 8 KB chunk.
                        if (downloadedBytes - lastReportedBytes >= progressIntervalBytes ||
                            (totalBytes > 0L && downloadedBytes == totalBytes)
                        ) {
                            lastReportedBytes = downloadedBytes
                            withContext(Dispatchers.Main.immediate) {
                                onProgress(downloadedBytes, totalBytes)
                            }
                        }
                    }
                    output.flush()
                }
            }

            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualHash.equals(MODEL_SHA256, ignoreCase = true)) {
                throw IllegalStateException(
                    "اعتبارسنجی SHA-256 مدل ناموفق بود؛ فایل دانلودشده قابل استفاده نیست."
                )
            }

            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("جایگزینی فایل مدل قبلی ناموفق بود.")
            }
            if (!temporary.renameTo(destination)) {
                throw IllegalStateException("ثبت نهایی فایل مدل ناموفق بود.")
            }
            destination
        } catch (error: Exception) {
            temporary.delete()
            throw error
        } finally {
            connection.disconnect()
        }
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
