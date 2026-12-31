#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <string>
#include <vector>
#include "llama.h"

#define AVA_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "AvaLlama", __VA_ARGS__)

static llama_model *g_model = nullptr;
static llama_context *g_context = nullptr;
static llama_sampler *g_sampler = nullptr;

static void release_model() {
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_context) { llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_ai_ava_assistant_LocalLlamaNative_nativeLoad(JNIEnv *env, jclass, jstring jpath) {
    release_model();
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    if (!path) return JNI_FALSE;

    llama_backend_init();
    llama_model_params model_params = llama_model_default_params();
    model_params.use_mmap = true;
    g_model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(jpath, path);
    if (!g_model) {
        AVA_LOGE("Could not load GGUF model");
        return JNI_FALSE;
    }

    llama_context_params context_params = llama_context_default_params();
    // Conservative context for phones with 6 GB RAM.
    context_params.n_ctx = 2048;
    context_params.n_batch = 256;
    context_params.n_ubatch = 128;
    context_params.n_threads = 4;
    context_params.n_threads_batch = 4;
    g_context = llama_init_from_model(g_model, context_params);
    if (!g_context) {
        AVA_LOGE("Could not create llama context");
        release_model();
        return JNI_FALSE;
    }
    g_sampler = llama_sampler_init_greedy();
    return g_sampler ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_ai_ava_assistant_LocalLlamaNative_nativeGenerate(JNIEnv *env, jclass, jstring jprompt, jint max_tokens) {
    if (!g_model || !g_context || !g_sampler) {
        return env->NewStringUTF("موتور زبانی هنوز بارگذاری نشده است.");
    }
    const char *raw = env->GetStringUTFChars(jprompt, nullptr);
    if (!raw) return env->NewStringUTF("");
    std::string prompt(raw);
    env->ReleaseStringUTFChars(jprompt, raw);

    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::vector<llama_token> tokens(prompt.size() + 128);
    int32_t token_count = llama_tokenize(vocab, prompt.c_str(), (int32_t)prompt.size(),
                                         tokens.data(), (int32_t)tokens.size(), true, false);
    if (token_count < 0) {
        tokens.resize((size_t)(-token_count));
        token_count = llama_tokenize(vocab, prompt.c_str(), (int32_t)prompt.size(),
                                     tokens.data(), (int32_t)tokens.size(), true, false);
    }
    if (token_count <= 0) return env->NewStringUTF("متن ورودی قابل پردازش نیست.");
    tokens.resize((size_t)token_count);

    llama_memory_clear(llama_get_memory(g_context), true);
    llama_sampler_reset(g_sampler);
    llama_batch batch = llama_batch_get_one(tokens.data(), (int32_t)tokens.size());
    if (llama_decode(g_context, batch) != 0) {
        return env->NewStringUTF("پردازش ورودی توسط موتور محلی ناموفق بود.");
    }

    std::string output;
    const llama_token eos = llama_vocab_eos(vocab);
    const llama_token eot = llama_vocab_eot(vocab);
    const int limit = std::clamp((int)max_tokens, 16, 512);
    for (int i = 0; i < limit; ++i) {
        llama_token next = llama_sampler_sample(g_sampler, g_context, -1);
        if (next == eos || next == eot) break;
        llama_sampler_accept(g_sampler, next);
        char piece[256];
        int n = llama_token_to_piece(vocab, next, piece, sizeof(piece), 0, true);
        if (n > 0) output.append(piece, (size_t)n);
        batch = llama_batch_get_one(&next, 1);
        if (llama_decode(g_context, batch) != 0) break;
    }
    return env->NewStringUTF(output.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_ai_ava_assistant_LocalLlamaNative_nativeRelease(JNIEnv *, jclass) {
    release_model();
}
