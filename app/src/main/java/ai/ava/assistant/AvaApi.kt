package ai.ava.assistant

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AvaChatReply(
    val conversationId: String,
    val reply: String
)

data class AvaMemory(
    val id: String,
    val content: String,
    val createdAt: String
)

object AvaApi {
    private suspend fun authorizedConnection(path: String, method: String): HttpURLConnection {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("ابتدا با حساب Google وارد شو.")
        val token = user.getIdToken(false).await().token
            ?: throw IllegalStateException("توکن ورود در دسترس نیست.")
        return (URL(BuildConfig.AVA_API_BASE_URL.trimEnd('/') + path)
            .openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
    }


    suspend fun createAnamSessionToken(): String = withContext(Dispatchers.IO) {
        val connection = authorizedConnection("/v1/anam/session", "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write("{}") }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(body.ifBlank { "{}" })
            if (code !in 200..299) {
                throw IllegalStateException(json.optString("detail").ifBlank { "دریافت توکن آواتار ناموفق بود؛ کد $code" })
            }
            json.getString("sessionToken")
        } finally {
            connection.disconnect()
        }
    }

    suspend fun sendChat(message: String, conversationId: String?): AvaChatReply = withContext(Dispatchers.IO) {
        val connection = authorizedConnection("/v1/chat", "POST").apply {
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 75_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val payload = JSONObject().put("message", message)
            if (!conversationId.isNullOrBlank()) payload.put("conversation_id", conversationId)
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(payload.toString()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(body.ifBlank { "{}" })
            if (code !in 200..299) {
                val detail = json.optString("detail").ifBlank { "خطای سرور: $code" }
                throw IllegalStateException(detail)
            }
            AvaChatReply(json.getString("conversation_id"), json.getString("reply"))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun checkHealth(): String = withContext(Dispatchers.IO) {
        val connection = (URL(BuildConfig.AVA_API_BASE_URL.trimEnd('/') + "/health")
            .openConnection() as HttpURLConnection).apply {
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
        val connection = (URL(BuildConfig.AVA_API_BASE_URL.trimEnd('/') + "/v1/me")
            .openConnection() as HttpURLConnection).apply {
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

    suspend fun listMemories(): List<AvaMemory> = withContext(Dispatchers.IO) {
        val connection = authorizedConnection("/v1/memories", "GET")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("دریافت حافظه‌ها ناموفق بود؛ کد ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val array = JSONArray(body)
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                AvaMemory(
                    id = item.getString("id"),
                    content = item.getString("content"),
                    createdAt = item.optString("created_at")
                )
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun saveMemory(content: String): AvaMemory = withContext(Dispatchers.IO) {
        val connection = authorizedConnection("/v1/memories", "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use {
                it.write(JSONObject().put("content", content).toString())
            }
            if (connection.responseCode != HttpURLConnection.HTTP_CREATED) {
                throw IllegalStateException("ذخیره حافظه ناموفق بود؛ کد ${connection.responseCode}")
            }
            val item = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            AvaMemory(
                id = item.getString("id"),
                content = item.getString("content"),
                createdAt = item.optString("created_at")
            )
        } finally {
            connection.disconnect()
        }
    }

    suspend fun deleteMemory(id: String) = withContext(Dispatchers.IO) {
        val safeId = java.net.URLEncoder.encode(id, "UTF-8")
        val connection = authorizedConnection("/v1/memories/$safeId", "DELETE")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("حذف حافظه ناموفق بود؛ کد ${connection.responseCode}")
            }
        } finally {
            connection.disconnect()
        }
    }
}
