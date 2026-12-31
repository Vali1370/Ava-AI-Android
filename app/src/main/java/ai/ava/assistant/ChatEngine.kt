package ai.ava.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Chat transport boundary. LocalChatEngine never falls back to the network.
 */
enum class ChatMode {
    LOCAL,
    ONLINE
}

interface ChatEngine {
    suspend fun send(message: String, conversationId: String?): AvaChatReply
}

object OnlineChatEngine : ChatEngine {
    override suspend fun send(message: String, conversationId: String?): AvaChatReply {
        return AvaApi.sendChat(message, conversationId)
    }
}

class LocalModelNotInstalledException : IllegalStateException(
    "مدل زبانی آفلاین نصب نشده است. برای حفظ حریم خصوصی، پیام به سرور ارسال نشد."
)

class LocalInferenceException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

/**
 * First native inference adapter. Each request is self-contained for now;
 * persistent multi-turn local conversation context will be added with local history.
 */
object LocalChatEngine : ChatEngine {
    @Volatile
    private var loadedModelPath: String? = null
    private val nativeLock = Any()

    override suspend fun send(message: String, conversationId: String?): AvaChatReply =
        withContext(Dispatchers.IO) {
            require(message.isNotBlank()) { "پیام خالی است." }
            val context = AvaApplicationContext.require()
            val modelFile = LocalModelStore.modelFile(context)
            if (!modelFile.isFile || modelFile.length() == 0L) {
                throw LocalModelNotInstalledException()
            }

            synchronized(nativeLock) {
                try {
                    if (loadedModelPath != modelFile.absolutePath) {
                        if (!LocalModelStore.isInstalledAndValid(context)) {
                            throw LocalInferenceException("فایل مدل ناقص یا نامعتبر است؛ دوباره آن را دریافت کن.")
                        }
                        if (!LocalLlamaNative.nativeLoad(modelFile.absolutePath)) {
                            throw LocalInferenceException("بارگذاری مدل روی گوشی ناموفق بود؛ حافظه یا سازگاری مدل را بررسی کن.")
                        }
                        loadedModelPath = modelFile.absolutePath
                    }

                    val prompt = buildString {
                        append("<|im_start|>system\n")
                        append("تو آوا هستی؛ دستیار فارسی‌زبان، دقیق، دوستانه و مفید. ")
                        append("پاسخ را به زبان فارسی و روشن بنویس. اگر پاسخ را نمی‌دانی، صادقانه بگو. ")
                        append("از ساختن اطلاعات و ادعای دسترسی به اینترنت خودداری کن.")
                        append("<|im_end|>\n")
                        append("<|im_start|>user\n")
                        append(message.trim())
                        append("<|im_end|>\n")
                        append("<|im_start|>assistant\n")
                    }
                    val answer = LocalLlamaNative.nativeGenerate(prompt, 256).trim()
                    if (answer.isBlank()) {
                        throw LocalInferenceException("مدل اجرا شد اما پاسخی تولید نکرد.")
                    }
                    AvaChatReply(
                        conversationId = conversationId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                        reply = answer
                    )
                } catch (error: LocalInferenceException) {
                    throw error
                } catch (error: LinkageError) {
                    loadedModelPath = null
                    throw LocalInferenceException("کتابخانه موتور آفلاین در این نسخه بارگذاری نشد.", error)
                } catch (error: Exception) {
                    throw LocalInferenceException(
                        error.localizedMessage ?: "اجرای مدل آفلاین ناموفق بود.",
                        error
                    )
                }
            }
        }

    fun release() {
        synchronized(nativeLock) {
            runCatching { LocalLlamaNative.nativeRelease() }
            loadedModelPath = null
        }
    }
}

/**
 * Application context holder set by AvaApplication on startup.
 * Keeps the engine independent from Activity lifecycles.
 */
object AvaApplicationContext {
    @Volatile private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun require(): Context = appContext
        ?: throw IllegalStateException("زمینه برنامه هنوز آماده نشده است.")
}
