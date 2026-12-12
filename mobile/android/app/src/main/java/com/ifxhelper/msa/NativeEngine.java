package com.ifxhelper.msa;

final class NativeEngine {
    static final boolean AVAILABLE;
    static { boolean ok; try { System.loadLibrary("msa_native"); ok = true; } catch (LinkageError e) { ok = false; } AVAILABLE = ok; }
    // Only the process-wide worker may load/generate/unload; cancel is atomic.
    static native void begin();
    static native void cancel();
    static native void load(byte[] path, int threads, int context);
    static native byte[] generate(byte[][] messages, int maxTokens, boolean probe);
    static native void unload();
}
