package com.noam.gemma;

public final class Llama {
    static { System.loadLibrary("gemmajni"); }
    public interface LoadCallback { void onProgress(float p); }
    public interface GenCallback { boolean onToken(byte[] utf8); void onPrefill(int done, int total); }
    /** returns "" on success, otherwise an error message */
    public static native String load(String path, int threads, int threadsBatch, int nCtx, LoadCallback cb);
    public static native void setShard(String path);
    public static native void setGrammar(String gbnf);
    /** sampling overrides from the settings; negative = the model's default */
    public static native void setSampling(int topK, float topP, float minP, float presence, float repeat, int lastN, int seed);
    public static native boolean saveCkpts(String path);
    public static native int loadCkpts(String path);
    public static native String loadVision(String mmprojPath, int maxImageTokens);
    public static native boolean hasVision();
    public static native void setThreads(int n, int nBatch);
    /** must be called before load(): reserves rollback state for MTP speculative decoding */
    public static native void wantMtp(boolean on, int nDraft);
    /** the model carries its own MTP layer (Qwen4 GSQ-RCO): load it with the model; then loadMtp("") */
    public static native void selfMtp(boolean on);
    /** use the loaded MTP drafter or not, and its draft length (no reload) */
    public static native void mtpUse(boolean on, int n);
    /** reasoning effort passed to the chat template (Qwen4: xhigh/high/low/off; "" = default) */
    public static native void setReasoningEffort(String effort);
    /** keep earlier steps' thinking in the rendered prompt (exact KV reuse across fix rounds) */
    public static native void setPreserveThinking(boolean on);
    public static native String loadMtp(String mtpPath);
    public static native boolean hasMtp();
    public static native boolean canRollback();
    /** messages rendered with the model's own chat template (UTF-8); empty if unavailable */
    public static native byte[] applyTemplate(byte[][] roles, byte[][] contents, boolean think);
    public static native boolean isLoaded();
    public static native void stop();
    public static native void unload();
    public static native void resetCache();
    /** returns "prefillTok,prefillMs,genTok,genMs,reused,drafted,accepted" or "ERR:msg" */
    public static native String generate(byte[] prompt, byte[][] images, int maxTokens, float temp, int maxDraft, GenCallback cb);
    // second, fast engine that can run at the same time as the main one (text only)
    public static native String fastLoad(String path, int threads, int nCtx);
    public static native void fastUnload();
    public static native boolean fastLoaded();
    public static native void fastStop();
    public static native void fastThreads(int n);
    public static native byte[] fastTemplate(byte[][] roles, byte[][] contents, boolean think);
    public static native String fastGenerate(byte[] prompt, int maxTok, float temp, GenCallback cb);
}
