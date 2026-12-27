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
            if (code == HttpURLConnection.HTTP_OK) "سرور آوا در دسترس است."
            else "سرور پاسخ داد؛ کد وضعیت: $code"
        } catch (error: Exception) {
            "اتصال برقرار نشد: ${error.localizedMessage ?: "خطای شبکه"}"
        } finally {
            connection.disconnect()
        }
    }

    suspend fun verifySession(firebaseIdToken: String): String = withContext(Dispatchers.IO) {
        val endpoint = BuildConfig.AVA_API_BASE_URL.trimEnd('/') + "/v1/me"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Authorization", "Bearer $firebaseIdToken")
            setRequestProperty("Accept", "application/json")
        }
        try {
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> "سرور هویت حساب Google را با موفقیت تأیید کرد."
                HttpURLConnection.HTTP_UNAUTHORIZED -> "ورود Google انجام شد، اما سرور توکن را نپذیرفت."
                HttpURLConnection.HTTP_UNAVAILABLE -> "ورود Google انجام شد؛ احراز هویت Firebase روی سرور هنوز تنظیم نشده است."
                else -> "ورود Google انجام شد؛ پاسخ سرور: ${connection.responseCode}"
            }
        } catch (error: Exception) {
            "ورود Google انجام شد؛ سرور فعلاً در دسترس نیست."
        } finally {
            connection.disconnect()
        }
    }
}
