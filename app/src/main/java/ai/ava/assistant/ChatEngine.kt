package ai.ava.assistant

/**
 * Chat transport boundary. UI code must choose an engine explicitly;
 * LocalChatEngine must never fall back to OnlineChatEngine.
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
    "مدل زبانی آفلاین هنوز نصب نشده است. برای حفظ حریم خصوصی، پیام به سرور ارسال نشد."
)

object LocalChatEngine : ChatEngine {
    override suspend fun send(message: String, conversationId: String?): AvaChatReply {
        // Deliberately no network fallback. llama.cpp will be connected in the next stage.
        throw LocalModelNotInstalledException()
    }
}
