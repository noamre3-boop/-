#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include "llama.h"

static llama_model *g_model = nullptr;
static int g_threads = 4;
static std::atomic<bool> g_stop{false};

static size_t utf8_complete(const std::string &s) {
    size_t i = 0, n = s.size(), last = 0;
    while (i < n) {
        unsigned char c = (unsigned char) s[i];
        size_t len = c < 0x80 ? 1 : (c >> 5) == 6 ? 2 : (c >> 4) == 14 ? 3 : (c >> 3) == 30 ? 4 : 1;
        if (i + len > n) break;
        i += len; last = i;
    }
    return last;
}

static std::string jbytes(JNIEnv *env, jbyteArray a) {
    jsize n = env->GetArrayLength(a);
    std::string s(n, '\0');
    env->GetByteArrayRegion(a, 0, n, (jbyte *) s.data());
    return s;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_noam_gemma_Llama_load(JNIEnv *env, jclass, jstring jpath, jint threads) {
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    llama_backend_init();
    const char *p = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    g_model = llama_model_load_from_file(p, mp);
    env->ReleaseStringUTFChars(jpath, p);
    g_threads = threads > 0 ? threads : 4;
    return g_model != nullptr;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_noam_gemma_Llama_isLoaded(JNIEnv *, jclass) { return g_model != nullptr; }

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_stop(JNIEnv *, jclass) { g_stop = true; }

extern "C" JNIEXPORT jstring JNICALL
Java_com_noam_gemma_Llama_generate(JNIEnv *env, jclass, jbyteArray jprompt, jint maxTok, jint nCtx,
                                   jfloat temp, jobject cb) {
    if (!g_model) return env->NewStringUTF("no model loaded");
    g_stop = false;
    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::string prompt = jbytes(env, jprompt);

    int n = -llama_tokenize(vocab, prompt.data(), (int32_t) prompt.size(), nullptr, 0, true, true);
    if (n <= 0) return env->NewStringUTF("tokenize failed");
    std::vector<llama_token> toks(n);
    llama_tokenize(vocab, prompt.data(), (int32_t) prompt.size(), toks.data(), n, true, true);
    int keep = nCtx - maxTok - 8;
    if ((int) toks.size() > keep) toks.erase(toks.begin() + 1, toks.end() - (keep - 1));

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = g_threads;
    cp.n_threads_batch = g_threads;
    llama_context *ctx = llama_init_from_model(g_model, cp);
    if (!ctx) return env->NewStringUTF("context init failed (out of memory?)");

    for (size_t i = 0; i < toks.size(); i += 512) {
        int len = (int) std::min<size_t>(512, toks.size() - i);
        if (llama_decode(ctx, llama_batch_get_one(toks.data() + i, len)) != 0) {
            llama_free(ctx);
            return env->NewStringUTF("decode failed");
        }
        if (g_stop) { llama_free(ctx); return env->NewStringUTF(""); }
    }

    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(64));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.95f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    jclass cls = env->GetObjectClass(cb);
    jmethodID onTok = env->GetMethodID(cls, "onToken", "([B)Z");
    std::string pending;
    char buf[512];
    for (int i = 0; i < maxTok && !g_stop; i++) {
        llama_token t = llama_sampler_sample(smpl, ctx, -1);
        if (llama_vocab_is_eog(vocab, t)) break;
        int k = llama_token_to_piece(vocab, t, buf, sizeof(buf), 0, true);
        if (k > 0) pending.append(buf, k);
        size_t c = utf8_complete(pending);
        if (c > 0) {
            jbyteArray arr = env->NewByteArray((jsize) c);
            env->SetByteArrayRegion(arr, 0, (jsize) c, (const jbyte *) pending.data());
            jboolean go = env->CallBooleanMethod(cb, onTok, arr);
            env->DeleteLocalRef(arr);
            pending.erase(0, c);
            if (!go) break;
        }
        if (llama_decode(ctx, llama_batch_get_one(&t, 1)) != 0) break;
    }
    llama_sampler_free(smpl);
    llama_free(ctx);
    return env->NewStringUTF("");
}
