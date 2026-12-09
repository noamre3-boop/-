#include <jni.h>
#include <string>
#include <sys/stat.h>
#include <sys/mman.h>
#include <unistd.h>
#include <vector>
#include <atomic>
#include <mutex>
#include <chrono>
#include <algorithm>
#include <cstdio>
#include <cstring>
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"
#include "common.h"
#include "sampling.h"
#include "speculative.h"
#include "chat.h"

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static llama_sampler *g_smpl = nullptr;
static bool g_lfm = false;   // Liquid LFM2/2.5: its own recommended sampling
static bool g_qwen = false;  // Qwen3.5/3.6: its own recommended sampling + language guard
// language guard: tokens in scripts the user never asked for (Cyrillic, CJK, Korean, Thai) can never be sampled.
// Heavily quantized / expert-pruned models drift into Russian or Chinese; this makes it impossible.
static std::vector<llama_logit_bias> g_ban;
static void build_lang_ban(const llama_vocab *vocab) {
    g_ban.clear();
    const int n = llama_vocab_n_tokens(vocab);
    char buf[128];
    for (int t = 0; t < n; t++) {
        if (llama_vocab_is_control(vocab, t) || llama_vocab_is_eog(vocab, t)) continue;
        int k = llama_token_to_piece(vocab, t, buf, sizeof(buf), 0, false);
        if (k <= 0) continue;
        const unsigned char *u = (const unsigned char *) buf;
        bool bad = false;
        for (int i = 0; i < k && !bad;) {
            unsigned cp = 0; int len = 1;
            if (u[i] < 0x80) cp = u[i];
            else if ((u[i] & 0xE0) == 0xC0 && i + 1 < k) { cp = ((u[i] & 0x1F) << 6) | (u[i + 1] & 0x3F); len = 2; }
            else if ((u[i] & 0xF0) == 0xE0 && i + 2 < k) { cp = ((u[i] & 0x0F) << 12) | ((u[i + 1] & 0x3F) << 6) | (u[i + 2] & 0x3F); len = 3; }
            else if ((u[i] & 0xF8) == 0xF0) { len = 4; cp = 0x20000; }
            bad = (cp >= 0x0400 && cp <= 0x052F) || (cp >= 0x0E00 && cp <= 0x0E7F) || (cp >= 0x3040 && cp <= 0x30FF) ||
                  (cp >= 0x3400 && cp <= 0x9FFF) || (cp >= 0xAC00 && cp <= 0xD7AF) || (cp >= 0xF900 && cp <= 0xFAFF) || cp == 0x20000;
            i += len;
        }
        if (bad) g_ban.push_back({(llama_token) t, -INFINITY});
    }
}
static mtmd_context *g_mtmd = nullptr;
static float g_temp = -1.f;
static int g_nctx = 0;
static bool g_can_rollback = true;   // false for recurrent / hybrid models (Qwen3.5 DeltaNet, LFM2 conv)
static int g_threads = 4;
static std::vector<llama_token> g_cache;   // tokens in KV cache (text path)
// Recurrent/hybrid models (Qwen3.5 DeltaNet, LFM2) cannot roll the cache back, so a new request that only
// shares the system prompt would re-read everything. We save the model state right after the system turn
// and restore it instead (a few MB, saves seconds per request with the long Gami Kit system prompt).
struct Ckpt { std::vector<llama_token> toks; std::vector<uint8_t> data; };
static std::vector<Ckpt> g_ckpts;
static bool force_ckpt() { const char *e = getenv("GAMI_FORCE_CKPT"); return e && *e == '1'; }
static size_t sys_end(const llama_vocab *vocab, const std::vector<llama_token> &t) {
    for (size_t i = 1; i + 1 < t.size() && i < 8192; i++) if (llama_vocab_is_eog(vocab, t[i])) return i + 1;
    return 0;
}
static bool g_dirty = false;               // KV holds image tokens -> must clear
static std::atomic<bool> g_stop{false};

// ---- Gemma 4 MTP drafter (official multi-token-prediction heads, speculative decoding)
static common_params g_cp;
static common_speculative *g_spec = nullptr;
static common_speculative_init_result_ptr g_spec_init;
static llama_context *g_ctx_dft = nullptr;
static common_sampler *g_csmpl = nullptr;
static float g_ctemp = -1.f;
static int g_mtp_n = 3;
static bool g_want_mtp = false;
static bool g_self_mtp = false;   // Qwen4 GGUFs that carry their own MTP layer: no separate drafter file
static bool g_mtp_off = false;   // MTP loaded but not used (the speed test found plain decoding faster)
static int g_mtp_res = 3;         // drafts reserved at load (rollback state); n can go lower at runtime
static common_chat_templates_ptr g_tmpls;   // the model's own chat template (jinja), works for any GGUF

static void free_mtp() {
    if (g_spec) { common_speculative_free(g_spec); g_spec = nullptr; }
    g_spec_init.reset();
    g_ctx_dft = nullptr;
    if (g_csmpl) { common_sampler_free(g_csmpl); g_csmpl = nullptr; }
    g_ctemp = -1.f;
}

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
    g_tmpls.reset();
    free_mtp();
    free_vision();
    if (g_smpl) { llama_sampler_free(g_smpl); g_smpl = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_cache.clear(); g_ckpts.clear();
    g_dirty = false;
    g_temp = -1.f;
}

static bool g_qwen4 = false;
static std::string g_grammar;   // GBNF for the next generations ("" = free text)
/** user sampling overrides from the settings; a negative value = the model's own default */
struct SampOv { int k = -1; float p = -1, m = -1, pres = -1, rep = -1; int lastN = -1; int seed = -1; };
static SampOv g_sov; static int g_sov_ver = 0, g_sov_built = -1;
static int g_ckpt_ver = 0, g_ckpt_saved = -1;
static std::string g_shard;
static bool g_preserve = false;   // render past thinking (current task) instead of dropping it
static std::string g_reff;   // reasoning effort for templates that take it (Qwen4); "" = the template's default

static bool load_progress(float p, void *ud) {
    auto *cb = (LoadCb *) ud;
    if (cb && cb->obj && cb->mid) cb->env->CallVoidMethod(cb->obj, cb->mid, (jfloat) p);
    return !g_stop.load();
}

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_setPreserveThinking(JNIEnv *, jclass, jboolean on) { g_preserve = on; }

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_setReasoningEffort(JNIEnv *env, jclass, jstring je) {
    const char *e = je ? env->GetStringUTFChars(je, nullptr) : nullptr;
    g_reff = e ? e : "";
    if (e) env->ReleaseStringUTFChars(je, e);
}

/** GBNF grammar for the following generations ("" = none) */
extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_setSampling(JNIEnv *, jclass, jint k, jfloat p, jfloat m, jfloat pres, jfloat rep, jint lastN, jint seed) {
    SampOv o; o.k = k; o.p = p; o.m = m; o.pres = pres; o.rep = rep; o.lastN = lastN; o.seed = seed;
    if (memcmp(&o, &g_sov, sizeof o) != 0) { g_sov = o; g_sov_ver++; }
}

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_setGrammar(JNIEnv *env, jclass, jstring jg) {
    const char *p = jg ? env->GetStringUTFChars(jg, nullptr) : nullptr;
    g_grammar = p ? p : "";
    if (p) env->ReleaseStringUTFChars(jg, p);
}

/** Persist the system-prompt state snapshots: after an app restart the first answer skips re-reading the system prompt. */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_noam_gemma_Llama_saveCkpts(JNIEnv *env, jclass, jstring jpath) {
    if (!g_ctx || g_ckpts.empty() || g_ckpt_saved == g_ckpt_ver) return JNI_FALSE;
    const char *p = env->GetStringUTFChars(jpath, nullptr);
    std::string path(p), tmp = path + ".tmp";
    env->ReleaseStringUTFChars(jpath, p);
    FILE *f = fopen(tmp.c_str(), "wb");
    if (!f) return JNI_FALSE;
    const uint32_t magic = 0x314B4347, nv = (uint32_t) llama_vocab_n_tokens(llama_model_get_vocab(g_model)), nc = (uint32_t) g_ckpts.size();
    bool ok = fwrite(&magic, 4, 1, f) == 1 && fwrite(&nv, 4, 1, f) == 1 && fwrite(&nc, 4, 1, f) == 1;
    for (auto &c : g_ckpts) {
        if (!ok) break;
        uint32_t nt = (uint32_t) c.toks.size(); uint64_t nd = c.data.size();
        ok = fwrite(&nt, 4, 1, f) == 1 && fwrite(c.toks.data(), sizeof(llama_token), nt, f) == nt &&
             fwrite(&nd, 8, 1, f) == 1 && fwrite(c.data.data(), 1, nd, f) == nd;
    }
    ok = (fclose(f) == 0) && ok;
    if (ok) ok = rename(tmp.c_str(), path.c_str()) == 0;
    if (!ok) { remove(tmp.c_str()); return JNI_FALSE; }
    g_ckpt_saved = g_ckpt_ver;
    return JNI_TRUE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_noam_gemma_Llama_loadCkpts(JNIEnv *env, jclass, jstring jpath) {
    if (!g_ctx || g_can_rollback) return 0;
    const char *p = env->GetStringUTFChars(jpath, nullptr);
    FILE *f = fopen(p, "rb");
    env->ReleaseStringUTFChars(jpath, p);
    if (!f) return 0;
    uint32_t magic = 0, nv = 0, nc = 0;
    std::vector<Ckpt> got;
    bool ok = fread(&magic, 4, 1, f) == 1 && fread(&nv, 4, 1, f) == 1 && fread(&nc, 4, 1, f) == 1 &&
              magic == 0x314B4347 && nv == (uint32_t) llama_vocab_n_tokens(llama_model_get_vocab(g_model)) && nc <= 8;
    for (uint32_t i = 0; ok && i < nc; i++) {
        Ckpt c; uint32_t nt = 0; uint64_t nd = 0;
        ok = fread(&nt, 4, 1, f) == 1 && nt > 0 && nt < (uint32_t) g_nctx;
        if (ok) { c.toks.resize(nt); ok = fread(c.toks.data(), sizeof(llama_token), nt, f) == nt; }
        if (ok) ok = fread(&nd, 8, 1, f) == 1 && nd > 0 && nd < (1ull << 31);
        if (ok) { c.data.resize(nd); ok = fread(c.data.data(), 1, nd, f) == nd; }
        if (ok) got.push_back(std::move(c));
    }
    fclose(f);
    if (!ok || got.empty()) return 0;
    // check that a snapshot really fits this context before trusting the file
    if (llama_state_seq_set_data(g_ctx, got[0].data.data(), got[0].data.size(), 0) == 0) {
        llama_memory_clear(llama_get_memory(g_ctx), true);
        return 0;
    }
    g_cache = got[0].toks;
    g_ckpts = std::move(got);
    g_ckpt_saved = g_ckpt_ver;
    return (jint) g_ckpts.size();
}


/** After loading, the model file's pages stay mapped in this process even where the weights were copied into the
 *  ARM repack buffer (Ornith 9B: 3.6 GB copy + 5.5 GB mapped file = 9.1 GB, Android kills the app on 12 GB).
 *  Drop them from this process: the copy is used from now on, the few tensors read straight from the file come back
 *  from the page cache on first use. The file mapping is read-only and shared, so nothing is lost. */
static long long drop_mapped(ino_t ino) {
    if (!ino) return 0;
    FILE *f = fopen("/proc/self/maps", "r");
    if (!f) return 0;
    char line[1024]; long long n = 0;
    while (fgets(line, sizeof line, f)) {
        unsigned long a = 0, b = 0, off = 0, in = 0; char perm[8] = {0}; unsigned dmaj = 0, dmin = 0;
        if (sscanf(line, "%lx-%lx %7s %lx %x:%x %lu", &a, &b, perm, &off, &dmaj, &dmin, &in) != 7) continue;
        if ((ino_t) in != ino || perm[1] == 'w') continue;
        if (madvise((void *) a, b - a, MADV_DONTNEED) == 0) n += (long long) (b - a);
    }
    fclose(f);
    return n;
}
static ino_t ino_of(const char *path) { struct stat st{}; return stat(path, &st) == 0 ? st.st_ino : 0; }
static long long g_dropped = 0;

/** extra GGUF file loaded together with the next model (Qwen4 engram / PLE table kept in its own file); "" = none */
extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_setShard(JNIEnv *env, jclass, jstring jpath) {
    const char *p = jpath ? env->GetStringUTFChars(jpath, nullptr) : nullptr;
    g_shard = p ? p : "";
    if (p) env->ReleaseStringUTFChars(jpath, p);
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
    // Qwen4: the n-gram "engram" table (5-20 GB) is read row by row from flash, never loaded into RAM
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;
    { struct stat st{}; const bool have = stat(p, &st) == 0; const bool big = !g_shard.empty() || (have && st.st_size > 7LL * 1024 * 1024 * 1024);
      mp.lazy_mode = big ? LLAMA_LAZY_MODE_ON : LLAMA_LAZY_MODE_AUTO;   // small models: unchanged behaviour
      // the model file does not fit in RAM (e.g. Qwen4 13.4 GB on a 12 GB phone): skip reading it all in at load
      const long long ram = (long long) sysconf(_SC_PHYS_PAGES) * (long long) sysconf(_SC_PAGE_SIZE);
      const long long need = (long long) st.st_size + 3LL * 1024 * 1024 * 1024;
      // a mid-size model (Ornith 9B Q4_K_M 5.7 GB on a 12 GB phone) is also copied into the ARM repack buffer: reading the whole
      // file in first doubles the RAM at load (page cache + copy) and Android kills the app, so it is read only as needed
      const bool dbl = have && st.st_size > 2LL * 1024 * 1024 * 1024 && ram > 0 && ram < 2 * (long long) st.st_size + 4LL * 1024 * 1024 * 1024;
      if ((big && ram > 0 && ram < need) || dbl) setenv("LLAMA_NO_PREFETCH", "1", 1); else unsetenv("LLAMA_NO_PREFETCH"); }
    mp.load_mtp = g_want_mtp && g_self_mtp;   // keep the model's own MTP layer (0.5 GB) instead of skipping it
    if (!g_shard.empty()) {
        const char *paths[2] = {p, g_shard.c_str()};
        g_model = llama_model_load_from_splits(paths, 2, mp);
    } else {
        g_model = llama_model_load_from_file(p, mp);
    }
    unsetenv("LLAMA_NO_PREFETCH");   // only for this (main) model, never for the small companion
    struct stat mst{}; const ino_t main_ino = g_shard.empty() && stat(p, &mst) == 0 && mst.st_size <= 7LL * 1024 * 1024 * 1024 ? mst.st_ino : 0;   // lazy big models read from their mapping on demand: leave them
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
    if (g_want_mtp) cp.n_rs_seq = (uint32_t) g_mtp_n;
    g_mtp_res = g_mtp_n; g_mtp_off = false;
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
    g_can_rollback = common_context_can_seq_rm(g_ctx) == COMMON_CONTEXT_SEQ_RM_TYPE_PART;
    { char arch[64] = {0}; llama_model_meta_val_str(g_model, "general.architecture", arch, sizeof(arch)); g_lfm = strncmp(arch, "lfm2", 4) == 0; g_qwen4 = strncmp(arch, "qwen4", 5) == 0; g_qwen = strncmp(arch, "qwen3", 5) == 0 || g_qwen4; }
    build_lang_ban(llama_model_get_vocab(g_model));
    if (g_smpl) { llama_sampler_free(g_smpl); g_smpl = nullptr; } g_temp = -1.f;
    try { g_tmpls = common_chat_templates_init(g_model, ""); } catch (...) { g_tmpls.reset(); }
    g_dropped = drop_mapped(main_ino);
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
    if (!g_mtmd || !mtmd_support_vision(g_mtmd)) { free_vision(); return env->NewStringUTF("קובץ הראייה לא מתאים למודל הזה. ראייה עובדת רק עם מודל VL (למשל LFM2.5 VL 450M) יחד עם קובץ ה-mmproj שלו."); }
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_wantMtp(JNIEnv *, jclass, jboolean on, jint nDraft) {
    g_want_mtp = on;
    g_mtp_n = std::max(1, std::min((int) nDraft, 6));
}

/** use the loaded MTP drafter or not, and how many tokens it guesses (1..reserved); no reload needed */
extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_mtpUse(JNIEnv *, jclass, jboolean on, jint n) {
    g_mtp_off = !on;
    if (n > 0) g_mtp_n = std::max(1, std::min((int) n, g_mtp_res));
}

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_selfMtp(JNIEnv *, jclass, jboolean on) { g_self_mtp = on; }

extern "C" JNIEXPORT jstring JNICALL
Java_com_noam_gemma_Llama_loadMtp(JNIEnv *env, jclass, jstring jpath) {
    if (!g_ctx) return env->NewStringUTF("המודל לא טעון");
    free_mtp();
    const char *p = env->GetStringUTFChars(jpath, nullptr);
    std::string path(p);
    env->ReleaseStringUTFChars(jpath, p);
    try {
        if (common_context_can_seq_rm(g_ctx) != COMMON_CONTEXT_SEQ_RM_TYPE_PART &&
            common_context_can_seq_rm(g_ctx) != COMMON_CONTEXT_SEQ_RM_TYPE_RS)
            return env->NewStringUTF("ההקשר לא תומך בגלגול לאחור");
        g_cp = common_params();
        g_cp.n_ctx = g_nctx;
        g_cp.n_batch = 512;
        g_cp.n_ubatch = 512;
        g_cp.n_gpu_layers = 0;
        g_cp.cpuparams.n_threads = g_threads;
        g_cp.cpuparams_batch.n_threads = g_threads;
        g_cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
        g_cp.swa_full = true;
        g_cp.speculative.types = { COMMON_SPECULATIVE_TYPE_DRAFT_MTP };
        g_cp.speculative.draft.mparams.path = path;
        g_cp.speculative.draft.n_max = g_mtp_n;
        g_cp.speculative.draft.n_min = 0;
        g_cp.speculative.draft.n_gpu_layers = 0;
        g_cp.speculative.draft.backend_sampling = false;
        g_cp.speculative.draft.cpuparams.n_threads = g_threads;
        g_cp.speculative.draft.cpuparams_batch.n_threads = g_threads;
        common_params pd = common_base_params_to_speculative(g_cp);
        g_spec_init = common_speculative_init_from_params(pd, g_model, g_ctx);
        g_ctx_dft = g_spec_init ? g_spec_init->context() : nullptr;
        if (!g_ctx_dft) { free_mtp(); return env->NewStringUTF("טעינת ה-MTP נכשלה"); }
        if (g_spec_init->model() && !common_speculative_are_compatible(g_model, g_spec_init->model())) { free_mtp(); return env->NewStringUTF("קובץ ה-MTP לא מתאים למודל"); }
        g_cp.speculative.draft.ctx_tgt = g_ctx;
        g_cp.speculative.draft.ctx_dft = g_ctx_dft;
        g_spec = common_speculative_init(g_cp.speculative, 1);
        if (!g_spec) { free_mtp(); return env->NewStringUTF("אתחול MTP נכשל"); }
        llama_memory_clear(llama_get_memory(g_ctx), true);
        g_cache.clear(); g_ckpts.clear();
    } catch (const std::exception &e) {
        free_mtp();
        return env->NewStringUTF((std::string("MTP: ") + e.what()).c_str());
    }
    return env->NewStringUTF("");
}

/** Render a conversation with the model's own chat template. Returns "" if the template can't be applied. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_noam_gemma_Llama_applyTemplate(JNIEnv *env, jclass, jobjectArray roles, jobjectArray contents, jboolean think) {
    if (!g_tmpls) return env->NewByteArray(0);
    common_chat_templates_inputs in;
    const jsize n = env->GetArrayLength(roles);
    for (jsize i = 0; i < n; i++) {
        auto r = (jbyteArray) env->GetObjectArrayElement(roles, i);
        auto c = (jbyteArray) env->GetObjectArrayElement(contents, i);
        common_chat_msg m;
        m.role = jbytes(env, r);
        m.content = jbytes(env, c);
        env->DeleteLocalRef(r); env->DeleteLocalRef(c);
        // keep the thinking of this task's earlier steps: the prompt then repeats exactly what was generated,
        // so the KV cache is reused instead of re-reading the whole previous answer on every fix round
        if (g_preserve && m.role == "assistant") {
            size_t a = m.content.find_first_not_of(" \n");
            size_t e = m.content.find("</think>");
            if (a != std::string::npos && m.content.compare(a, 7, "<think>") == 0 && e != std::string::npos && e > a) {
                std::string th = m.content.substr(a + 7, e - a - 7), rest = m.content.substr(e + 8);
                while (!th.empty() && th.front() == '\n') th.erase(0, 1);
                while (!th.empty() && th.back() == '\n') th.pop_back();
                while (!rest.empty() && rest.front() == '\n') rest.erase(0, 1);
                m.reasoning_content = th; m.content = rest;
            }
        }
        in.messages.push_back(m);
    }
    if (g_preserve) in.chat_template_kwargs["preserve_reasoning"] = "true";
    in.add_generation_prompt = true;
    in.enable_thinking = think;
    if (!g_reff.empty()) in.chat_template_kwargs["reasoning_effort"] = "\"" + g_reff + "\"";   // Qwen4: xhigh / high / low / off
    std::string out;
    for (int attempt = 0; attempt < 2 && out.empty(); attempt++) {
        in.use_jinja = attempt == 0;
        try { out = common_chat_templates_apply(g_tmpls.get(), in).prompt.str(); } catch (...) { out.clear(); }
    }
    jbyteArray a = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(a, 0, (jsize) out.size(), (const jbyte *) out.data());
    return a;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_noam_gemma_Llama_canRollback(JNIEnv *, jclass) { return g_can_rollback; }

extern "C" JNIEXPORT jboolean JNICALL
Java_com_noam_gemma_Llama_hasMtp(JNIEnv *, jclass) { return g_spec != nullptr; }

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
    if (g_ctx_dft) llama_memory_clear(llama_get_memory(g_ctx_dft), true);
    g_cache.clear(); g_ckpts.clear();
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

// Speculative generation with the official Gemma 4 MTP drafter (common_speculative).
// Keeps the target's KV-cache prefix between turns; the drafter context is trimmed in lockstep.
static jstring gen_mtp(JNIEnv *env, jobject cb, jmethodID onTok, jmethodID onPre, const llama_vocab *vocab,
                       const std::vector<llama_token> &toks, int maxTok, float temp) {
    llama_memory_t mem = llama_get_memory(g_ctx), memd = llama_get_memory(g_ctx_dft);
    const size_t n = toks.size();
    size_t common = 0;
    while (common < g_cache.size() && common + 1 < n && g_cache[common] == toks[common]) common++;
    if (common < g_cache.size()) {
        bool ok = llama_memory_seq_rm(mem, 0, (llama_pos) common, -1) && llama_memory_seq_rm(memd, 0, (llama_pos) common, -1);
        if (!ok) { llama_memory_clear(mem, true); llama_memory_clear(memd, true); common = 0; }
        g_cache.resize(common);
    }
    const int reused = (int) common;
    const int total = (int) (n - 1 - common);
    double t0 = now_ms();
    try {
        for (size_t i = common; i + 1 < n;) {
            int len = (int) std::min<size_t>(512, n - 1 - i);
            common_batch b(g_ctx);
            for (int k = 0; k < len; k++) b.add(toks[i + k], (llama_pos) (i + k), 0, false);
            if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, b.get()) != 0 || !common_speculative_process(g_spec, b)) {
                llama_memory_clear(mem, true); llama_memory_clear(memd, true); g_cache.clear();
                return env->NewStringUTF("ERR:decode failed (out of memory?)");
            }
            g_cache.insert(g_cache.end(), toks.begin() + i, toks.begin() + i + len);
            i += len;
            env->CallVoidMethod(cb, onPre, (jint) (i - common), (jint) total);
            if (g_stop) return env->NewStringUTF("0,0,0,0,0,0,0");
        }
    } catch (const std::exception &e) {
        llama_memory_clear(mem, true); llama_memory_clear(memd, true); g_cache.clear();
        return env->NewStringUTF((std::string("ERR:") + e.what()).c_str());
    }
    double t1 = now_ms();

    static int csov_built = -1;
    if (!g_csmpl || g_ctemp != temp || csov_built != g_sov_ver) {
        if (g_csmpl) common_sampler_free(g_csmpl);
        // same choices as the plain path: the user's overrides, else the model family's own defaults
        const SampOv &o = g_sov;
        common_params_sampling sp;
        sp.temp = temp <= 0.01f ? 0.0f : temp;
        sp.top_k = o.k >= 0 ? o.k : g_lfm ? 50 : 20;
        sp.top_p = o.p >= 0 ? o.p : g_qwen ? 0.8f : 0.95f;
        sp.min_p = o.m >= 0 ? o.m : g_lfm ? 0.15f : g_qwen ? 0.0f : 0.05f;
        sp.penalty_last_n = o.lastN >= 0 ? o.lastN : 192;
        sp.penalty_repeat = o.rep >= 0 ? o.rep : g_lfm ? 1.05f : 1.0f;
        sp.penalty_present = o.pres >= 0 ? o.pres : g_qwen4 ? 1.5f : g_qwen ? 0.35f : 0.0f;
        if (sp.temp <= 0.0f) { sp.penalty_present = 0.0f; sp.penalty_repeat = 1.0f; }   // greedy: same tokens as the plain path
        sp.logit_bias = g_ban;   // language guard: no Cyrillic / CJK tokens the user never asked for (as in the plain path)
        if (o.seed >= 0) sp.seed = (uint32_t) o.seed;
        g_csmpl = common_sampler_init(g_model, sp);
        g_ctemp = temp;
        csov_built = g_sov_ver;
    } else {
        common_sampler_reset(g_csmpl);
    }

    llama_tokens prompt_tgt(toks.begin(), toks.end() - 1);
    llama_token id_last = toks.back();
    int n_past = (int) n - 1;
    common_speculative_begin(g_spec, 0, prompt_tgt);
    common_batch bt(g_ctx);
    llama_tokens draft;
    std::string pending;
    char buf[256];
    int gen = 0, drafted = 0, accepted = 0;
    bool stop = false, eos = false;
    try {
        while (!stop && !eos && !g_stop && gen < maxTok && n_past + 2 < g_nctx) {
            int nmax = std::min({g_mtp_n, g_nctx - n_past - 3, maxTok - gen - 1});
            draft.clear();
            if (nmax > 0) {
                common_speculative_get_draft_params(g_spec, 0) = {true, nmax, (llama_pos) n_past, id_last, &prompt_tgt, &draft};
                common_speculative_draft(g_spec);
                if ((int) draft.size() > nmax) draft.resize(nmax);
            }
            llama_memory_seq_rm(memd, 0, n_past, -1);
            bt.clear();
            bt.add(id_last, n_past, 0, true);
            for (size_t i = 0; i < draft.size(); i++) bt.add(draft[i], n_past + 1 + (llama_pos) i, 0, true);
            if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, bt.get()) != 0) break;
            if (!common_speculative_process(g_spec, bt)) break;
            n_past++;
            auto ids = common_sampler_sample_and_accept_n(g_csmpl, g_ctx, draft);
            if (ids.empty()) break;
            common_speculative_accept(g_spec, 0, (uint16_t) (ids.size() - 1));
            drafted += (int) draft.size();
            accepted += (int) ids.size() - 1;
            n_past += (int) ids.size() - 1;
            for (size_t i = 0; i < ids.size(); i++) {
                prompt_tgt.push_back(id_last);
                id_last = ids[i];
                if (llama_vocab_is_eog(vocab, id_last)) { eos = true; break; }
                int k = llama_token_to_piece(vocab, id_last, buf, sizeof(buf), 0, true);
                if (k > 0) pending.append(buf, k);
                gen++;
                size_t c = utf8_complete(pending);
                if (c > 0) {
                    jbyteArray arr = env->NewByteArray((jsize) c);
                    env->SetByteArrayRegion(arr, 0, (jsize) c, (const jbyte *) pending.data());
                    jboolean go = env->CallBooleanMethod(cb, onTok, arr);
                    env->DeleteLocalRef(arr);
                    pending.erase(0, c);
                    if (!go) { stop = true; break; }
                }
                if (gen >= maxTok) break;
            }
            n_past = (int) prompt_tgt.size();
            llama_memory_seq_rm(mem, 0, n_past, -1);
            llama_memory_seq_rm(memd, 0, n_past, -1);
        }
    } catch (const std::exception &e) {
        llama_memory_clear(mem, true); llama_memory_clear(memd, true); g_cache.clear();
        return env->NewStringUTF((std::string("ERR:") + e.what()).c_str());
    }
    g_cache = prompt_tgt;
    double t2 = now_ms();
    char out[160];
    snprintf(out, sizeof(out), "%d,%.0f,%d,%.0f,%d,%d,%d", total, t1 - t0, gen, t2 - t1, reused, drafted, accepted);
    return env->NewStringUTF(out);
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

    if (g_dirty) {
        llama_memory_clear(mem, true);
        if (g_ctx_dft) llama_memory_clear(llama_get_memory(g_ctx_dft), true);
        g_cache.clear(); g_dirty = false;
    }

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

        if (g_spec && g_ctx_dft && !g_mtp_off && toks.size() >= 2) {
            return gen_mtp(env, cb, onTok, onPre, vocab, toks, maxTok, temp);
        }

        const bool rollback = g_can_rollback && !force_ckpt();
        size_t common = 0;
        while (common < g_cache.size() && common < toks.size() && g_cache[common] == toks[common]) common++;
        if (common == toks.size()) common--;
        size_t lcp = 0;   // prefix shared with the previous request (a good place for a checkpoint)
        if (common < g_cache.size()) {
            // recurrent models cannot drop a suffix: restore the longest saved state that fits, otherwise start over
            if (!rollback || !llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) {
                lcp = common;
                llama_memory_clear(mem, true); common = 0;
                const Ckpt *best = nullptr;
                for (auto &c : g_ckpts)
                    if (c.toks.size() < toks.size() && (!best || c.toks.size() > best->toks.size()) &&
                        std::equal(c.toks.begin(), c.toks.end(), toks.begin())) best = &c;
                if (best) {
                    if (llama_state_seq_set_data(g_ctx, best->data.data(), best->data.size(), 0) > 0) { common = best->toks.size(); g_cache = best->toks; }
                    else llama_memory_clear(mem, true);
                }
            }
            g_cache.resize(common);
        }
        // recurrent models: save the state at the end of the system turn and where requests start to differ
        std::vector<size_t> cks;
        if (!rollback) {
            for (size_t c : {sys_end(vocab, toks), lcp}) {
                if (c <= common || c + 1 >= toks.size() || c < 64) continue;
                bool have = false;
                for (auto &k : g_ckpts) if (k.toks.size() == c && std::equal(k.toks.begin(), k.toks.end(), toks.begin())) have = true;
                if (!have && std::find(cks.begin(), cks.end(), c) == cks.end()) cks.push_back(c);
            }
            std::sort(cks.begin(), cks.end());
        }
        reused = (int) common;
        total = (int) (toks.size() - common);
        for (size_t i = common; i < toks.size();) {
            int len = (int) std::min<size_t>(512, toks.size() - i);
            for (size_t c : cks) if (i < c && i + len > c) { len = (int) (c - i); break; }
            if (llama_decode(g_ctx, llama_batch_get_one(toks.data() + i, len)) != 0) {
                llama_memory_clear(mem, true); g_cache.clear();
                return env->NewStringUTF("ERR:decode failed (out of memory?)");
            }
            g_cache.insert(g_cache.end(), toks.begin() + i, toks.begin() + i + len);
            i += len;
            if (std::find(cks.begin(), cks.end(), i) != cks.end()) {
                Ckpt c; c.toks.assign(toks.begin(), toks.begin() + i);
                size_t sz = llama_state_seq_get_size(g_ctx, 0);
                c.data.resize(sz);
                if (sz && llama_state_seq_get_data(g_ctx, c.data.data(), sz, 0) == sz) {
                    g_ckpts.insert(g_ckpts.begin(), std::move(c));
                    if (g_ckpts.size() > 3) g_ckpts.pop_back();
                    g_ckpt_ver++;
                }
            }
            env->CallVoidMethod(cb, onPre, (jint) (i - common), (jint) total);
            if (g_stop) return env->NewStringUTF("0,0,0,0,0,0,0");
        }
        hist = g_cache;
        n_past = (int) g_cache.size();
    }
    double t1 = now_ms();

    // ---- sampler (rebuilt only when temperature changes)
    if (!g_smpl || g_temp != temp || g_sov_built != g_sov_ver) {
        if (g_smpl) llama_sampler_free(g_smpl);
        g_sov_built = g_sov_ver;
        const SampOv &o = g_sov;
        g_smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (temp <= 0.01f) {
            if (!g_ban.empty()) llama_sampler_chain_add(g_smpl, llama_sampler_init_logit_bias(llama_vocab_n_tokens(vocab), (int32_t) g_ban.size(), g_ban.data()));
            llama_sampler_chain_add(g_smpl, llama_sampler_init_greedy());
        } else {
            if (!g_ban.empty()) llama_sampler_chain_add(g_smpl, llama_sampler_init_logit_bias(llama_vocab_n_tokens(vocab), (int32_t) g_ban.size(), g_ban.data()));
            llama_sampler_chain_add(g_smpl, llama_sampler_init_top_k(o.k >= 0 ? o.k : g_lfm ? 50 : 20));
            if (o.pres >= 0 || o.rep >= 0) llama_sampler_chain_add(g_smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), o.lastN >= 0 ? o.lastN : 192, o.rep >= 0 ? o.rep : 1.0f, 0.0f, o.pres >= 0 ? o.pres : 0.0f));
            else if (g_lfm) llama_sampler_chain_add(g_smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, 1.05f, 0.0f, 0.0f));   // LFM2.5: repetition_penalty 1.05 (after top-k: cheap)
            // Qwen3.6 (non-thinking): top_p 0.8; a light presence penalty stops the "says it twice" loops of quantized builds
            else if (g_qwen) llama_sampler_chain_add(g_smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 192, 1.0f, 0.0f, g_qwen4 ? 1.5f : 0.35f));   // Qwen4 2-bit builds loop without the official 1.5
            llama_sampler_chain_add(g_smpl, llama_sampler_init_top_p(o.p >= 0 ? o.p : g_qwen ? 0.8f : 0.95f, 1));
            llama_sampler_chain_add(g_smpl, llama_sampler_init_min_p(o.m >= 0 ? o.m : g_lfm ? 0.15f : g_qwen ? 0.0f : 0.05f, 1));   // LFM2.5: min_p 0.15; Qwen: 0; others: cuts junk tokens
            llama_sampler_chain_add(g_smpl, llama_sampler_init_temp(temp));
            llama_sampler_chain_add(g_smpl, llama_sampler_init_dist(o.seed >= 0 ? (uint32_t) o.seed : LLAMA_DEFAULT_SEED));
        }
        g_temp = temp;
    }

    // ---- grammar-constrained output (e.g. the JSON game spec): a separate chain so the cached one stays as is
    struct ChainGuard { llama_sampler *p = nullptr; ~ChainGuard() { if (p) llama_sampler_free(p); } } gchain;
    if (!g_grammar.empty()) {
        llama_sampler *gs = llama_sampler_init_grammar(vocab, g_grammar.c_str(), "root");
        if (gs) {
            gchain.p = llama_sampler_chain_init(llama_sampler_chain_default_params());
            if (!g_ban.empty()) llama_sampler_chain_add(gchain.p, llama_sampler_init_logit_bias(llama_vocab_n_tokens(vocab), (int32_t) g_ban.size(), g_ban.data()));
            llama_sampler_chain_add(gchain.p, gs);
            if (temp <= 0.01f) llama_sampler_chain_add(gchain.p, llama_sampler_init_greedy());
            else {
                llama_sampler_chain_add(gchain.p, llama_sampler_init_top_k(20));
                llama_sampler_chain_add(gchain.p, llama_sampler_init_temp(temp));
                llama_sampler_chain_add(gchain.p, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
            }
        }
    }
    llama_sampler *smpl = gchain.p ? gchain.p : g_smpl;

    // ---- generation with n-gram speculative decoding
    std::string pending;
    char buf[256];
    int gen = 0, drafted = 0, accepted = 0;
    bool stop = false;
    // recurrent / hybrid models (Qwen3.6 DeltaNet, LFM2 conv) cannot drop KV cells: speculate with a state snapshot
    // instead (copy before verifying, restore + replay the accepted tokens on a miss)
    const bool snap = !g_can_rollback;
    // measured on CI: correct, but x1.01 on hybrid models — not worth the risk/memory of a full state copy per step
    const int maxD = (snap || gchain.p) ? 0 : std::max(0, std::min((int) maxDraft, 16));
    std::vector<uint8_t> snapBuf;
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
    int dmax = std::min(maxD, 4), cooldown = 3, misses = 0;   // first steps plain: measures the baseline speed
    // drafting must PAY: compare ms per produced token with and without it; switch it off when it does not
    double plainMs = 0, specMs = 0; int plainN = 0, specN = 0, specRounds = 0; bool specOff = false;
    llama_token cur = llama_sampler_sample(smpl, g_ctx, -1);
    while (!stop && !g_stop && gen < maxTok) {
        if (llama_vocab_is_eog(vocab, cur)) break;
        if (!emit(cur)) stop = true;
        gen++;
        if (n_past + 2 >= g_nctx) break;

        // build draft from history + current token
        draft.clear();
        if (cooldown > 0) cooldown--;
        else if (!stop && dmax > 0 && !specOff) {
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
        const llama_pos pos0 = n_past;
        add(cur, n_past);
        for (size_t i = 0; i < draft.size(); i++) add(draft[i], n_past + 1 + (llama_pos) i);
        bool snapped = false; const double tr0 = now_ms(); const int gen0 = gen;
        if (snap && !draft.empty()) {
            size_t sz = llama_state_seq_get_size(g_ctx, 0);
            snapBuf.resize(sz);
            snapped = sz && llama_state_seq_get_data(g_ctx, snapBuf.data(), sz, 0) == sz;
            if (!snapped) { draft.clear(); batch.n_tokens = 1; }
        }
        if (llama_decode(g_ctx, batch) != 0) break;
        push_hist(cur);
        if (stop) break;
        drafted += (int) draft.size();

        // verify: sample at each position; accept while it matches the draft
        size_t i = 0;
        llama_token next = llama_sampler_sample(smpl, g_ctx, 0);
        while (i < draft.size() && next == draft[i] && !g_stop) {
            if (llama_vocab_is_eog(vocab, next)) break;
            if (!emit(next)) { stop = true; }
            gen++; accepted++;
            push_hist(next);
            i++;
            if (stop || gen >= maxTok) break;
            next = llama_sampler_sample(smpl, g_ctx, (int32_t) i);
        }
        if ((i < draft.size() || stop) && !snapped) {
            // drop rejected draft tokens from the KV cache
            llama_memory_seq_rm(mem, 0, n_past, -1);
        } else if (snapped && i < draft.size()) {
            // recurrent: go back to the snapshot and replay only what was accepted (cur + i draft tokens)
            llama_state_seq_set_data(g_ctx, snapBuf.data(), snapBuf.size(), 0);
            batch.n_tokens = 0;
            add(cur, pos0);
            for (size_t k = 0; k < i; k++) add(draft[k], pos0 + 1 + (llama_pos) k);
            for (int k = 0; k < batch.n_tokens; k++) batch.logits[k] = (k == batch.n_tokens - 1);
            if (llama_decode(g_ctx, batch) != 0) break;
        }
        {   // speed bookkeeping (tokens produced this round = cur + accepted)
            const double dt = now_ms() - tr0; const int made = gen - gen0 + 1;
            if (draft.empty()) { plainMs += dt; plainN += made; }
            else { specMs += dt; specN += made; specRounds++;
                if (specRounds >= 6 && plainN >= 3 && specMs / specN > 0.92 * (plainMs / plainN)) specOff = true; }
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

// =====================================================================================
//  Second engine: a small FAST model that runs at the same time as the main model
//  (own model, context, sampler and template; text only). Used for plans, quick answers
//  and racing the main model on fixes.
// =====================================================================================
struct FastEngine {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    llama_sampler *smpl = nullptr;
    float temp = -1.f;
    common_chat_templates_ptr tmpls;
    std::vector<llama_token> cache;
    bool rollback = true;
    int nctx = 0;
    std::atomic<bool> stop{false};
    std::mutex mu;   // one generation at a time on this engine
};
static FastEngine g_fast;

static void fast_free() {
    if (g_fast.smpl) { llama_sampler_free(g_fast.smpl); g_fast.smpl = nullptr; }
    if (g_fast.ctx) { llama_free(g_fast.ctx); g_fast.ctx = nullptr; }
    if (g_fast.model) { llama_model_free(g_fast.model); g_fast.model = nullptr; }
    g_fast.tmpls.reset(); g_fast.cache.clear(); g_fast.temp = -1.f;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_noam_gemma_Llama_fastLoad(JNIEnv *env, jclass, jstring jpath, jint threads, jint nCtx) {
    std::lock_guard<std::mutex> lk(g_fast.mu);
    fast_free();
    static bool inited = false;
    if (!inited) { llama_backend_init(); inited = true; }
    const char *p = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.use_extra_bufts = true;
    g_fast.model = llama_model_load_from_file(p, mp);
    const ino_t fino = ino_of(p);
    env->ReleaseStringUTFChars(jpath, p);
    if (!g_fast.model) return env->NewStringUTF("fast model failed to load");
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx; cp.n_batch = 512; cp.n_ubatch = 512; cp.n_seq_max = 1;
    cp.n_threads = threads; cp.n_threads_batch = threads;
    cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
    cp.type_k = GGML_TYPE_Q8_0; cp.type_v = GGML_TYPE_Q8_0;
    cp.swa_full = true; cp.no_perf = true;
    g_fast.ctx = llama_init_from_model(g_fast.model, cp);
    if (!g_fast.ctx) {
        cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO; cp.type_k = GGML_TYPE_F16; cp.type_v = GGML_TYPE_F16;
        g_fast.ctx = llama_init_from_model(g_fast.model, cp);
    }
    if (!g_fast.ctx) { fast_free(); return env->NewStringUTF("fast context failed"); }
    g_fast.nctx = (int) llama_n_ctx(g_fast.ctx);
    g_fast.rollback = common_context_can_seq_rm(g_fast.ctx) == COMMON_CONTEXT_SEQ_RM_TYPE_PART;
    try { g_fast.tmpls = common_chat_templates_init(g_fast.model, ""); } catch (...) { g_fast.tmpls.reset(); }
    drop_mapped(fino);
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_fastUnload(JNIEnv *, jclass) { g_fast.stop = true; std::lock_guard<std::mutex> lk(g_fast.mu); fast_free(); }

extern "C" JNIEXPORT jboolean JNICALL
Java_com_noam_gemma_Llama_fastLoaded(JNIEnv *, jclass) { return g_fast.ctx != nullptr; }

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_fastStop(JNIEnv *, jclass) { g_fast.stop = true; }

extern "C" JNIEXPORT void JNICALL
Java_com_noam_gemma_Llama_fastThreads(JNIEnv *, jclass, jint n) { if (g_fast.ctx) llama_set_n_threads(g_fast.ctx, n, n); }

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_noam_gemma_Llama_fastTemplate(JNIEnv *env, jclass, jobjectArray roles, jobjectArray contents, jboolean think) {
    if (!g_fast.tmpls) return env->NewByteArray(0);
    common_chat_templates_inputs in;
    const jsize n = env->GetArrayLength(roles);
    for (jsize i = 0; i < n; i++) {
        auto r = (jbyteArray) env->GetObjectArrayElement(roles, i);
        auto c = (jbyteArray) env->GetObjectArrayElement(contents, i);
        common_chat_msg m; m.role = jbytes(env, r); m.content = jbytes(env, c);
        env->DeleteLocalRef(r); env->DeleteLocalRef(c);
        in.messages.push_back(m);
    }
    in.add_generation_prompt = true;
    in.enable_thinking = think;
    std::string out;
    for (int attempt = 0; attempt < 2 && out.empty(); attempt++) {
        in.use_jinja = attempt == 0;
        try { out = common_chat_templates_apply(g_fast.tmpls.get(), in).prompt.str(); } catch (...) { out.clear(); }
    }
    jbyteArray a = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(a, 0, (jsize) out.size(), (const jbyte *) out.data());
    return a;
}

// returns "prefillTok,prefillMs,genTok,genMs,reused" or "ERR:msg"
extern "C" JNIEXPORT jstring JNICALL
Java_com_noam_gemma_Llama_fastGenerate(JNIEnv *env, jclass, jbyteArray jprompt, jint maxTok, jfloat temp, jobject cb) {
    std::lock_guard<std::mutex> lk(g_fast.mu);
    if (!g_fast.ctx) return env->NewStringUTF("ERR:fast model not loaded");
    g_fast.stop = false;
    const llama_vocab *vocab = llama_model_get_vocab(g_fast.model);
    llama_memory_t mem = llama_get_memory(g_fast.ctx);
    jclass cls = env->GetObjectClass(cb);
    jmethodID onTok = env->GetMethodID(cls, "onToken", "([B)Z");
    jmethodID onPre = env->GetMethodID(cls, "onPrefill", "(II)V");
    std::string prompt = jbytes(env, jprompt);
    std::vector<llama_token> toks = common_tokenize(vocab, prompt, true, true);
    if (toks.empty()) return env->NewStringUTF("ERR:empty prompt");
    if ((int) toks.size() + 8 >= g_fast.nctx) return env->NewStringUTF("ERR:prompt too long for the fast model");
    double t0 = now_ms();
    size_t common = 0;
    while (common < g_fast.cache.size() && common < toks.size() && g_fast.cache[common] == toks[common]) common++;
    if (common == toks.size()) common--;
    if (common < g_fast.cache.size()) {
        if (!g_fast.rollback || !llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) { llama_memory_clear(mem, true); common = 0; }
        g_fast.cache.resize(common);
    }
    const int reused = (int) common, total = (int) (toks.size() - common);
    for (size_t i = common; i < toks.size();) {
        int len = (int) std::min<size_t>(512, toks.size() - i);
        if (llama_decode(g_fast.ctx, llama_batch_get_one(toks.data() + i, len)) != 0) {
            llama_memory_clear(mem, true); g_fast.cache.clear();
            return env->NewStringUTF("ERR:decode failed");
        }
        g_fast.cache.insert(g_fast.cache.end(), toks.begin() + i, toks.begin() + i + len);
        i += len;
        env->CallVoidMethod(cb, onPre, (jint) (i - common), (jint) total);
        if (g_fast.stop) return env->NewStringUTF("0,0,0,0,0");
    }
    double t1 = now_ms();
    if (!g_fast.smpl || g_fast.temp != temp) {
        if (g_fast.smpl) llama_sampler_free(g_fast.smpl);
        g_fast.smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (temp <= 0.01f) llama_sampler_chain_add(g_fast.smpl, llama_sampler_init_greedy());
        else {
            llama_sampler_chain_add(g_fast.smpl, llama_sampler_init_top_k(20));
            llama_sampler_chain_add(g_fast.smpl, llama_sampler_init_top_p(0.95f, 1));
            llama_sampler_chain_add(g_fast.smpl, llama_sampler_init_min_p(0.05f, 1));
            llama_sampler_chain_add(g_fast.smpl, llama_sampler_init_temp(temp));
            llama_sampler_chain_add(g_fast.smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        }
        g_fast.temp = temp;
    }
    std::string pending; char buf[256]; int gen = 0;
    while (!g_fast.stop && gen < maxTok && (int) g_fast.cache.size() + 2 < g_fast.nctx) {
        llama_token cur = llama_sampler_sample(g_fast.smpl, g_fast.ctx, -1);
        if (llama_vocab_is_eog(vocab, cur)) break;
        int k = llama_token_to_piece(vocab, cur, buf, sizeof(buf), 0, true);
        if (k > 0) pending.append(buf, k);
        gen++;
        size_t c = utf8_complete(pending);
        if (c > 0) {
            jbyteArray arr = env->NewByteArray((jsize) c);
            env->SetByteArrayRegion(arr, 0, (jsize) c, (const jbyte *) pending.data());
            jboolean go = env->CallBooleanMethod(cb, onTok, arr);
            env->DeleteLocalRef(arr);
            pending.erase(0, c);
            if (!go) break;
        }
        if (llama_decode(g_fast.ctx, llama_batch_get_one(&cur, 1)) != 0) break;
        g_fast.cache.push_back(cur);
    }
    double t2 = now_ms();
    char res[128];
    snprintf(res, sizeof(res), "%d,%.0f,%d,%.0f,%d", total, t1 - t0, gen, t2 - t1, reused);
    return env->NewStringUTF(res);
}
