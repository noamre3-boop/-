#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <chrono>
#include <algorithm>
#include <cstdio>
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static llama_sampler *g_smpl = nullptr;
static mtmd_context *g_mtmd = nullptr;
static float g_temp = -1.f;
static int g_nctx = 0;
static int g_threads = 4;
static std::vector<llama_token> g_cache;   // tokens in KV cache (text path)
static bool g_dirty = false;               // KV holds image tokens -> must clear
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

static void free_vision() { if (g_mtmd) { mtmd_free(g_mtmd); g_mtmd = nullptr; } }

static void free_all() {
    free_vision();
    if (g_smpl) { llama_sampler_free(g_smpl); g_smpl = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_cache.clear();
    g_dirty = false;
    g_temp = -1.f;
}

static bool load_progress(float p, void *ud) {
    auto *cb = (LoadCb *) ud;
    if (cb && cb->obj && cb->mid) cb->env->CallVoidMethod(cb->obj, cb->mid, (jfloat) p);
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
    mp.use_extra_bufts = true;          // runtime repack of Q4_0 for ARM (KleidiAI / i8mm) kernels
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
    cp.swa_full = true;                 // allows KV reuse + speculative rollback
    cp.no_perf = true;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) {
        cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
        cp.type_k = GGML_TYPE_F16;
        cp.type_v = GGML_TYPE_F16;
        g_ctx = llama_init_from_model(g_model, cp);
    }
    if (!g_ctx) { free_all(); return env->NewStringUTF("יצירת הקשר נכשלה (נסה זיכרון שיחה קטן יותר)"); }
    g_nctx = (int) llama_n_ctx(g_ctx);
    g_threads = threads;
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_noam_gemma_Llama_loadVision(JNIEnv *env, jclass, jstring jpath, jint maxImgTokens) {
    if (!g_model) return env->NewStringUTF("המודל לא טעון");
    free_vision();
    const char *p = env->GetStringUTFChars(jpath, nullptr);
    mtmd_context_params mp = mtmd_context_params_default();
    mp.use_gpu = false;
    mp.n_threads = g_threads;
    mp.print_timings = false;
    mp.warmup = false;
    mp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    mp.image_max_tokens = maxImgTokens > 0 ? maxImgTokens : 140;   // fewer image tokens = much faster encode
    g_mtmd = mtmd_init_from_file(p, g_model, mp);
    env->ReleaseStringUTFChars(jpath, p);
    if (!g_mtmd || !mtmd_support_vision(g_mtmd)) { free_vision(); return env->NewStringUTF("טעינת רכיב הראייה נכשלה"); }
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_setThreads(JNIEnv *, jclass, jint n, jint nb) {
    if (g_ctx) llama_set_n_threads(g_ctx, n, nb);
    g_threads = n;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_noam_gemma_Llama_hasVision(JNIEnv *, jclass) { return g_mtmd != nullptr; }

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
    g_dirty = false;
}

// ---- n-gram "prompt lookup" draft: find the latest earlier occurrence of the last
// n tokens and propose the tokens that followed it. Free (no draft model) and very
// effective when the answer repeats/copies text or code from the context.
static void ngram_draft(const std::vector<llama_token> &h, int maxDraft, std::vector<llama_token> &out) {
    out.clear();
    const int N = (int) h.size();
    for (int n = 5; n >= 3; n--) {   // n>=3: short matches are mostly noise and waste compute
        if (N < n + 1) continue;
        const llama_token *key = h.data() + N - n;
        for (int j = N - n - 1; j >= 0; j--) {
            if (h[j] != key[0]) continue;
            bool ok = true;
            for (int k = 1; k < n; k++) if (h[j + k] != key[k]) { ok = false; break; }
            if (!ok) continue;
            int start = j + n;
            for (int k = 0; k < maxDraft && start + k < N; k++) out.push_back(h[start + k]);
            if (!out.empty()) return;
        }
    }
}

// returns "prefillTok,prefillMs,genTok,genMs,reused,drafted,accepted" or "ERR:..."
extern "C" JNIEXPORT jstring JNICALL
Java_com_noam_gemma_Llama_generate(JNIEnv *env, jclass, jbyteArray jprompt, jobjectArray jimages,
                                   jint maxTok, jfloat temp, jint maxDraft, jobject cb) {
    if (!g_ctx) return env->NewStringUTF("ERR:המודל לא טעון");
    g_stop = false;
    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    llama_memory_t mem = llama_get_memory(g_ctx);
    std::string prompt = jbytes(env, jprompt);
    const int nImages = jimages ? env->GetArrayLength(jimages) : 0;

    jclass cls = env->GetObjectClass(cb);
    jmethodID onTok = env->GetMethodID(cls, "onToken", "([B)Z");
    jmethodID onPre = env->GetMethodID(cls, "onPrefill", "(II)V");

    if (g_dirty) { llama_memory_clear(mem, true); g_cache.clear(); g_dirty = false; }

    std::vector<llama_token> hist;   // text tokens used for n-gram lookup
    int n_past = 0, total = 0, reused = 0;
    double t0 = now_ms();

    if (nImages > 0) {
        // ---------------- vision path ----------------
        if (!g_mtmd) return env->NewStringUTF("ERR:רכיב הראייה לא טעון");
        std::vector<mtmd_bitmap *> bmps;
        for (int i = 0; i < nImages; i++) {
            auto arr = (jbyteArray) env->GetObjectArrayElement(jimages, i);
            std::string b = jbytes(env, arr);
            env->DeleteLocalRef(arr);
            auto w = mtmd_helper_bitmap_init_from_buf(g_mtmd, (const unsigned char *) b.data(), b.size(), false, mtmd_helper_init_opt_default());
            if (!w.bitmap) { for (auto *x : bmps) mtmd_bitmap_free(x); return env->NewStringUTF("ERR:לא ניתן לקרוא את התמונה"); }
            bmps.push_back(w.bitmap);
        }
        mtmd_input_text txt{prompt.c_str(), prompt.size(), true, true};
        mtmd_input_chunks *chunks = mtmd_input_chunks_init();
        int r = mtmd_tokenize(g_mtmd, chunks, &txt, (const mtmd_bitmap **) bmps.data(), bmps.size());
        for (auto *x : bmps) mtmd_bitmap_free(x);
        if (r != 0) { mtmd_input_chunks_free(chunks); return env->NewStringUTF("ERR:עיבוד התמונה נכשל"); }
        total = (int) mtmd_helper_get_n_tokens(chunks);
        if (total + maxTok + 8 > g_nctx) { mtmd_input_chunks_free(chunks); return env->NewStringUTF("ERR:השיחה ארוכה מדי לתמונה, התחל שיחה חדשה או הגדל זיכרון שיחה"); }
        for (size_t i = 0; i < mtmd_input_chunks_size(chunks); i++) {
            auto *ch = mtmd_input_chunks_get(chunks, i);
            if (mtmd_input_chunk_get_type(ch) == MTMD_INPUT_CHUNK_TYPE_TEXT) {
                size_t nt = 0;
                const llama_token *t = mtmd_input_chunk_get_tokens_text(ch, &nt);
                hist.insert(hist.end(), t, t + nt);
            }
        }
        llama_memory_clear(mem, true);
        g_cache.clear();
        g_dirty = true;
        llama_pos np = 0;
        const size_t nch = mtmd_input_chunks_size(chunks);
        int done = 0;
        for (size_t ci = 0; ci < nch && r == 0; ci++) {
            auto *ch = mtmd_input_chunks_get(chunks, ci);
            const bool img = mtmd_input_chunk_get_type(ch) != MTMD_INPUT_CHUNK_TYPE_TEXT;
            env->CallVoidMethod(cb, onPre, img ? -1 : done, total);   // -1 = encoding image
            r = mtmd_helper_eval_chunk_single(g_mtmd, g_ctx, ch, np, 0, 512, ci + 1 == nch, &np);
            done += (int) mtmd_input_chunk_get_n_tokens(ch);
            if (g_stop) { r = 0; break; }
        }
        mtmd_input_chunks_free(chunks);
        if (r != 0) { llama_memory_clear(mem, true); return env->NewStringUTF("ERR:פענוח התמונה נכשל"); }
        if (g_stop) return env->NewStringUTF("0,0,0,0,0,0,0");
        n_past = (int) np;
        env->CallVoidMethod(cb, onPre, total, total);
    } else {
        // ---------------- text path with KV-cache prefix reuse ----------------
        int n = -llama_tokenize(vocab, prompt.data(), (int32_t) prompt.size(), nullptr, 0, true, true);
        if (n <= 0) return env->NewStringUTF("ERR:tokenize");
        std::vector<llama_token> toks(n);
        llama_tokenize(vocab, prompt.data(), (int32_t) prompt.size(), toks.data(), n, true, true);
        int keep = g_nctx - maxTok - 8;
        if (keep < 256) { maxTok = g_nctx / 4; keep = g_nctx - maxTok - 8; }
        if ((int) toks.size() > keep) toks.erase(toks.begin() + 1, toks.end() - (keep - 1));

        size_t common = 0;
        while (common < g_cache.size() && common < toks.size() && g_cache[common] == toks[common]) common++;
        if (common == toks.size()) common--;
        if (common < g_cache.size()) {
            if (!llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) { llama_memory_clear(mem, true); common = 0; }
            g_cache.resize(common);
        }
        reused = (int) common;
        total = (int) (toks.size() - common);
        for (size_t i = common; i < toks.size();) {
            int len = (int) std::min<size_t>(512, toks.size() - i);
            if (llama_decode(g_ctx, llama_batch_get_one(toks.data() + i, len)) != 0) {
                llama_memory_clear(mem, true); g_cache.clear();
                return env->NewStringUTF("ERR:decode failed (out of memory?)");
            }
            g_cache.insert(g_cache.end(), toks.begin() + i, toks.begin() + i + len);
            i += len;
            env->CallVoidMethod(cb, onPre, (jint) (i - common), (jint) total);
            if (g_stop) return env->NewStringUTF("0,0,0,0,0,0,0");
        }
        hist = g_cache;
        n_past = (int) g_cache.size();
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

    // ---- generation with n-gram speculative decoding
    std::string pending;
    char buf[256];
    int gen = 0, drafted = 0, accepted = 0;
    bool stop = false;
    const int maxD = std::max(0, std::min((int) maxDraft, 16));
    llama_batch batch = llama_batch_init(maxD + 1, 0, 1);
    std::vector<llama_token> draft;

    auto emit = [&](llama_token t) -> bool {
        int k = llama_token_to_piece(vocab, t, buf, sizeof(buf), 0, true);
        if (k > 0) pending.append(buf, k);
        size_t c = utf8_complete(pending);
        if (c == 0) return true;
        jbyteArray arr = env->NewByteArray((jsize) c);
        env->SetByteArrayRegion(arr, 0, (jsize) c, (const jbyte *) pending.data());
        jboolean go = env->CallBooleanMethod(cb, onTok, arr);
        env->DeleteLocalRef(arr);
        pending.erase(0, c);
        return go;
    };
    auto push_hist = [&](llama_token t) {
        hist.push_back(t);
        if (!g_dirty) g_cache.push_back(t);
        n_past++;
    };

    // Adaptive drafting: every draft token costs a full forward + a 262k-vocab logits row,
    // so only draft while guesses are being accepted; back off fast when they are not.
    int dmax = std::min(maxD, 4), cooldown = 0, misses = 0;
    llama_token cur = llama_sampler_sample(g_smpl, g_ctx, -1);
    while (!stop && !g_stop && gen < maxTok) {
        if (llama_vocab_is_eog(vocab, cur)) break;
        if (!emit(cur)) stop = true;
        gen++;
        if (n_past + 2 >= g_nctx) break;

        // build draft from history + current token
        draft.clear();
        if (cooldown > 0) cooldown--;
        else if (!stop && dmax > 0) {
            hist.push_back(cur);
            ngram_draft(hist, std::min(dmax, g_nctx - n_past - 2), draft);
            hist.pop_back();
        }
        if (gen + (int) draft.size() > maxTok) draft.resize(std::max(0, maxTok - gen));

        batch.n_tokens = 0;
        auto add = [&](llama_token t, llama_pos pos) {
            int i = batch.n_tokens++;
            batch.token[i] = t; batch.pos[i] = pos; batch.n_seq_id[i] = 1; batch.seq_id[i][0] = 0; batch.logits[i] = 1;
        };
        add(cur, n_past);
        for (size_t i = 0; i < draft.size(); i++) add(draft[i], n_past + 1 + (llama_pos) i);
        if (llama_decode(g_ctx, batch) != 0) break;
        push_hist(cur);
        if (stop) break;
        drafted += (int) draft.size();

        // verify: sample at each position; accept while it matches the draft
        size_t i = 0;
        llama_token next = llama_sampler_sample(g_smpl, g_ctx, 0);
        while (i < draft.size() && next == draft[i] && !g_stop) {
            if (llama_vocab_is_eog(vocab, next)) break;
            if (!emit(next)) { stop = true; }
            gen++; accepted++;
            push_hist(next);
            i++;
            if (stop || gen >= maxTok) break;
            next = llama_sampler_sample(g_smpl, g_ctx, (int32_t) i);
        }
        if (i < draft.size() || stop) {
            // drop rejected draft tokens from the KV cache
            llama_memory_seq_rm(mem, 0, n_past, -1);
        }
        if (!draft.empty()) {
            if (i == draft.size()) { dmax = std::min(maxD, dmax + 2); misses = 0; }          // all accepted: be bolder
            else if (i == 0) { dmax = std::max(2, dmax / 2); if (++misses >= 2) { cooldown = 12; misses = 0; } }
            else { dmax = std::max(2, (int) i + 1); misses = 0; }
        }
        cur = next;
    }
    llama_batch_free(batch);
    double t2 = now_ms();

    char out[160];
    snprintf(out, sizeof(out), "%d,%.0f,%d,%.0f,%d,%d,%d", total, t1 - t0, gen, t2 - t1, reused, drafted, accepted);
    return env->NewStringUTF(out);
}
