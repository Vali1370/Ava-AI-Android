package ai.ava.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object AvaApi {
    suspend fun checkHealth(): String = withContext(Dispatchers.IO) {
        val endpoint = BuildConfig.AVA_API_BASE_URL.trimEnd('/') + "/health"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
        }
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                "سرور آوا در دسترس است."
            } else {
                "سرور پاسخ داد؛ کد وضعیت: $code"
            }
        } catch (error: Exception) {
            "اتصال برقرار نشد: ${error.localizedMessage ?: "خطای شبکه"}"
        } finally {
            connection.disconnect()
        }
    }
}
