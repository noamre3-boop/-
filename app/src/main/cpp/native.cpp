#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <chrono>
#include <algorithm>
#include "llama.h"

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static llama_sampler *g_smpl = nullptr;
static float g_temp = -1.f;
static int g_nctx = 0;
static std::vector<llama_token> g_cache;   // tokens currently in KV cache
static std::atomic<bool> g_stop{false};

struct LoadCb { JNIEnv *env; jobject obj; jmethodID mid; };

static double now_ms() {
    using namespace std::chrono;
    return duration<double, std::milli>(steady_clock::now().time_since_epoch()).count();
}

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

static void free_all() {
    if (g_smpl) { llama_sampler_free(g_smpl); g_smpl = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_cache.clear();
    g_temp = -1.f;
}

static bool load_progress(float p, void *ud) {
    auto *cb = (LoadCb *) ud;
    if (cb && cb->obj) cb->env->CallVoidMethod(cb->obj, cb->mid, (jfloat) p);
    return !g_stop.load();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_noam_gemma_Llama_load(JNIEnv *env, jclass, jstring jpath, jint threads, jint threadsBatch,
                               jint nCtx, jobject cb) {
    free_all();
    g_stop = false;
    static bool inited = false;
    if (!inited) { llama_backend_init(); inited = true; }

    LoadCb lcb{env, cb, cb ? env->GetMethodID(env->GetObjectClass(cb), "onProgress", "(F)V") : nullptr};
    const char *p = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.use_extra_bufts = true;          // runtime repack of Q4_0 for ARM kernels
    mp.progress_callback = load_progress;
    mp.progress_callback_user_data = &lcb;
    g_model = llama_model_load_from_file(p, mp);
    env->ReleaseStringUTFChars(jpath, p);
    if (!g_model) return env->NewStringUTF("טעינת המודל נכשלה (קובץ פגום או אין מספיק זיכרון)");

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_seq_max = 1;
    cp.n_threads = threads;
    cp.n_threads_batch = threadsBatch;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
    cp.type_k = GGML_TYPE_Q8_0;
    cp.type_v = GGML_TYPE_Q8_0;
    cp.swa_full = true;                 // allows reusing the KV cache between turns
    cp.no_perf = true;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) {
        // fallback without quantized cache / flash attention
        cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
        cp.type_k = GGML_TYPE_F16;
        cp.type_v = GGML_TYPE_F16;
        g_ctx = llama_init_from_model(g_model, cp);
    }
    if (!g_ctx) { free_all(); return env->NewStringUTF("יצירת הקשר נכשלה (נסה זיכרון שיחה קטן יותר)"); }
    g_nctx = (int) llama_n_ctx(g_ctx);
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_noam_gemma_Llama_isLoaded(JNIEnv *, jclass) { return g_ctx != nullptr; }

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_stop(JNIEnv *, jclass) { g_stop = true; }

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_unload(JNIEnv *, jclass) { free_all(); }

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_resetCache(JNIEnv *, jclass) {
    if (g_ctx) llama_memory_clear(llama_get_memory(g_ctx), true);
    g_cache.clear();
}

static bool decode_one(llama_token t) {
    llama_token tok = t;
    if (llama_decode(g_ctx, llama_batch_get_one(&tok, 1)) != 0) return false;
    g_cache.push_back(t);
    return true;
}

// returns "prefillTok,prefillMs,genTok,genMs,reused" or "ERR:..."
extern "C" JNIEXPORT jstring JNICALL
Java_com_noam_gemma_Llama_generate(JNIEnv *env, jclass, jbyteArray jprompt, jint maxTok,
                                   jfloat temp, jobject cb) {
    if (!g_ctx) return env->NewStringUTF("ERR:המודל לא טעון");
    g_stop = false;
    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::string prompt = jbytes(env, jprompt);

    int n = -llama_tokenize(vocab, prompt.data(), (int32_t) prompt.size(), nullptr, 0, true, true);
    if (n <= 0) return env->NewStringUTF("ERR:tokenize");
    std::vector<llama_token> toks(n);
    llama_tokenize(vocab, prompt.data(), (int32_t) prompt.size(), toks.data(), n, true, true);

    int keep = g_nctx - maxTok - 8;
    if (keep < 256) { maxTok = g_nctx / 4; keep = g_nctx - maxTok - 8; }
    if ((int) toks.size() > keep) toks.erase(toks.begin() + 1, toks.end() - (keep - 1));

    // ---- reuse the longest common prefix that is already in the KV cache
    llama_memory_t mem = llama_get_memory(g_ctx);
    size_t common = 0;
    while (common < g_cache.size() && common < toks.size() && g_cache[common] == toks[common]) common++;
    if (common == toks.size()) common--;           // must decode at least one token for logits
    if (common < g_cache.size()) {
        if (!llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) {
            llama_memory_clear(mem, true);
            common = 0;
        }
        g_cache.resize(common);
    }
    const int reused = (int) common;

    jclass cls = env->GetObjectClass(cb);
    jmethodID onTok = env->GetMethodID(cls, "onToken", "([B)Z");
    jmethodID onPre = env->GetMethodID(cls, "onPrefill", "(II)V");

    // ---- prefill
    double t0 = now_ms();
    const int total = (int) (toks.size() - common);
    for (size_t i = common; i < toks.size();) {
        int len = (int) std::min<size_t>(512, toks.size() - i);
        if (llama_decode(g_ctx, llama_batch_get_one(toks.data() + i, len)) != 0) {
            llama_memory_clear(mem, true); g_cache.clear();
            return env->NewStringUTF("ERR:decode failed (out of memory?)");
        }
        g_cache.insert(g_cache.end(), toks.begin() + i, toks.begin() + i + len);
        i += len;
        env->CallVoidMethod(cb, onPre, (jint) (i - common), (jint) total);
        if (g_stop) return env->NewStringUTF("0,0,0,0,0");
    }
    double t1 = now_ms();

    // ---- sampler (rebuilt only when temperature changes)
    if (!g_smpl || g_temp != temp) {
        if (g_smpl) llama_sampler_free(g_smpl);
        g_smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (temp <= 0.01f) {
            llama_sampler_chain_add(g_smpl, llama_sampler_init_greedy());
        } else {
            llama_sampler_chain_add(g_smpl, llama_sampler_init_top_k(40));
            llama_sampler_chain_add(g_smpl, llama_sampler_init_top_p(0.95f, 1));
            llama_sampler_chain_add(g_smpl, llama_sampler_init_temp(temp));
            llama_sampler_chain_add(g_smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        }
        g_temp = temp;
    }

    // ---- generation
    std::string pending;
    char buf[256];
    int gen = 0;
    for (; gen < maxTok && !g_stop; gen++) {
        llama_token t = llama_sampler_sample(g_smpl, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, t)) break;
        int k = llama_token_to_piece(vocab, t, buf, sizeof(buf), 0, true);
        if (k > 0) pending.append(buf, k);
        size_t c = utf8_complete(pending);
        bool go = true;
        if (c > 0) {
            jbyteArray arr = env->NewByteArray((jsize) c);
            env->SetByteArrayRegion(arr, 0, (jsize) c, (const jbyte *) pending.data());
            go = env->CallBooleanMethod(cb, onTok, arr);
            env->DeleteLocalRef(arr);
            pending.erase(0, c);
        }
        if (!decode_one(t)) { gen++; break; }
        if (!go) { gen++; break; }
        if ((int) g_cache.size() >= g_nctx - 2) { gen++; break; }
    }
    double t2 = now_ms();

    char out[128];
    snprintf(out, sizeof(out), "%d,%.0f,%d,%.0f,%d", total, t1 - t0, gen, t2 - t1, reused);
    return env->NewStringUTF(out);
}
