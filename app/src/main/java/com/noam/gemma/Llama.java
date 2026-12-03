package com.noam.gemma;

public final class Llama {
    static { System.loadLibrary("gemmajni"); }
    public interface TokenCallback { boolean onToken(byte[] utf8); }
    public static native boolean load(String path, int threads);
    public static native boolean isLoaded();
    public static native void stop();
    public static native String generate(byte[] prompt, int maxTokens, int nCtx, float temp, TokenCallback cb);
}
