package ai.ava.assistant

/**
 * JNI boundary for the locally bundled llama.cpp runtime.
 * The native library is packaged in the APK; model weights remain app-private files.
 */
object LocalLlamaNative {
    init {
        System.loadLibrary("ava_llama")
    }

    @JvmStatic external fun nativeLoad(modelPath: String): Boolean
    @JvmStatic external fun nativeGenerate(prompt: String, maxTokens: Int): String
    @JvmStatic external fun nativeRelease()
}
