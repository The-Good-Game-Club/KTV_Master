package com.ktv.app;

/** Native (JNI) memory helpers: NOT counted against the ART Java heap limit. */
public class NativeMem {
    static { System.loadLibrary("xmem"); }
    public static native long alloc(long bytes);
    public static native void free();
    public static native long rssKb();
}
