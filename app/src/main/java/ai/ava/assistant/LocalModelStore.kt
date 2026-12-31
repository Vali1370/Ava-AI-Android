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
        if (temporary.length() > MODEL_SIZE_BYTES) temporary.delete()

        // A complete leftover .part can be promoted after checksum verification.
        if (temporary.isFile && temporary.length() == MODEL_SIZE_BYTES) {
            if (sha256(temporary) == MODEL_SHA256) {
                if (destination.exists() && !destination.delete()) {
                    throw IllegalStateException("جایگزینی فایل مدل قبلی ناموفق بود.")
                }
                if (!temporary.renameTo(destination)) {
                    throw IllegalStateException("ثبت فایل مدل دانلودشده ناموفق بود.")
                }
                return@withContext destination
            }
            temporary.delete()
        }

        val existingBytes = if (temporary.isFile) temporary.length() else 0L
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AvaAI-Android")
            if (existingBytes > 0L) setRequestProperty("Range", "bytes=$existingBytes-")
        }

        try {
            val responseCode = connection.responseCode
            val append: Boolean
            val totalBytes: Long
            when (responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> {
                    val contentRange = connection.getHeaderField("Content-Range")
                        ?: throw IllegalStateException("سرور محدوده ادامه دانلود را اعلام نکرد.")
                    val match = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(contentRange)
                        ?: throw IllegalStateException("پاسخ ادامه دانلود از سرور معتبر نیست.")
                    val rangeStart = match.groupValues[1].toLong()
                    totalBytes = match.groupValues[3].toLong()
                    if (rangeStart != existingBytes || totalBytes != MODEL_SIZE_BYTES) {
                        throw IllegalStateException("محدوده فایل برای ادامه دانلود با مدل موردنظر مطابقت ندارد.")
                    }
                    append = true
                }
                HttpURLConnection.HTTP_OK -> {
                    // Server ignored Range; restart cleanly instead of corrupting the file.
                    append = false
                    totalBytes = connection.contentLengthLong
                    if (temporary.exists() && !temporary.delete()) {
                        throw IllegalStateException("شروع دوباره دانلود مدل ناموفق بود.")
                    }
                }
                else -> throw IllegalStateException("دانلود مدل ناموفق بود؛ کد HTTP: $responseCode")
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var downloadedBytes = if (append) existingBytes else 0L
            if (append) {
                temporary.inputStream().buffered().use { input ->
                    val hashBuffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(hashBuffer)
                        if (count < 0) break
                        digest.update(hashBuffer, 0, count)
                    }
                }
            }
            var lastReportedBytes = downloadedBytes
            val progressIntervalBytes = 1024L * 1024L

            connection.inputStream.buffered().use { input ->
                FileOutputStream(temporary, append).buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        downloadedBytes += count
                        if (downloadedBytes - lastReportedBytes >= progressIntervalBytes ||
                            downloadedBytes == MODEL_SIZE_BYTES
                        ) {
                            lastReportedBytes = downloadedBytes
                            withContext(Dispatchers.Main.immediate) {
                                onProgress(downloadedBytes, MODEL_SIZE_BYTES)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (downloadedBytes != MODEL_SIZE_BYTES || temporary.length() != MODEL_SIZE_BYTES) {
                throw IllegalStateException("دانلود کامل نشد؛ می‌توانی دوباره تلاش کنی تا از ادامه فایل استفاده شود.")
            }

            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualHash.equals(MODEL_SHA256, ignoreCase = true)) {
                temporary.delete()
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
            withContext(Dispatchers.Main.immediate) {
                onProgress(MODEL_SIZE_BYTES, MODEL_SIZE_BYTES)
            }
            destination
        } catch (error: Exception) {
            // Keep a valid partial file so the next attempt can resume it.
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
