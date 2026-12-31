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
 * First native inference adapter. Keeps a short, in-memory context per conversation.
 * The UI restores the latest exchange history from the private SQLite conversation store.
 */
object LocalChatEngine : ChatEngine {
    @Volatile
    private var loadedModelPath: String? = null
    private val nativeLock = Any()
    private val conversations = mutableMapOf<String, MutableList<Pair<String, String>>>()

    override suspend fun send(message: String, conversationId: String?): AvaChatReply =
        withContext(Dispatchers.IO) {
            require(message.isNotBlank()) { "پیام خالی است." }
            val context = AvaApplicationContext.require()
            val modelFile = LocalModelStore.modelFile(context)
            if (!modelFile.isFile || modelFile.length() == 0L) {
                throw LocalModelNotInstalledException()
            }

            val modelNeedsLoading = loadedModelPath != modelFile.absolutePath
            val modelIsValid = !modelNeedsLoading || LocalModelStore.isInstalledAndValid(context)
            if (!modelIsValid) {
                throw LocalInferenceException("فایل مدل ناقص یا نامعتبر است؛ دوباره آن را دریافت کن.")
            }

            synchronized(nativeLock) {
                try {
                    if (loadedModelPath != modelFile.absolutePath) {
                        if (!LocalLlamaNative.nativeLoad(modelFile.absolutePath)) {
                            throw LocalInferenceException("بارگذاری مدل روی گوشی ناموفق بود؛ حافظه یا سازگاری مدل را بررسی کن.")
                        }
                        loadedModelPath = modelFile.absolutePath
                    }

                    val activeConversationId = conversationId?.takeIf { it.isNotBlank() }
                        ?: UUID.randomUUID().toString()
                    val history = conversations.getOrPut(activeConversationId) { mutableListOf() }
                    val prompt = buildString {
                        append("<|im_start|>system\n")
                        append("تو آوا هستی؛ دستیار فارسی‌زبان، دقیق، دوستانه و مفید. ")
                        append("پاسخ را به زبان فارسی و روشن بنویس. اگر پاسخ را نمی‌دانی، صادقانه بگو. ")
                        append("از ساختن اطلاعات و ادعای دسترسی به اینترنت خودداری کن. ")
                        append("پاسخ را بدون نمایش روند استدلال داخلی ارائه کن.")
                        append("<|im_end|>\n")
                        history.takeLast(6).forEach { (userText, assistantText) ->
                            append("<|im_start|>user\n").append(userText).append("<|im_end|>\n")
                            append("<|im_start|>assistant\n").append(assistantText).append("<|im_end|>\n")
                        }
                        append("<|im_start|>user\n")
                        append(message.trim()).append(" /no_think")
                        append("<|im_end|>\n")
                        append("<|im_start|>assistant\n")
                    }
                    val answer = LocalLlamaNative.nativeGenerate(prompt, 256).trim()
                    if (answer.isBlank()) {
                        throw LocalInferenceException("مدل اجرا شد اما پاسخی تولید نکرد.")
                    }
                    history.add(message.trim() to answer)
                    while (history.size > 6) history.removeAt(0)
                    AvaChatReply(conversationId = activeConversationId, reply = answer)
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

    fun restoreConversation(conversationId: String, exchanges: List<Pair<String, String>>) {
        synchronized(nativeLock) {
            conversations[conversationId] = exchanges.takeLast(6).toMutableList()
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
