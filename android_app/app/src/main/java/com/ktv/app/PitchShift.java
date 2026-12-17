package com.ktv.app;

import java.io.File;

public class PitchShift {
    static { System.loadLibrary("pitch"); }

    /** shifts inWav by semitones (float, e.g. -2 .. +2) into outWav. returns 0 on success. */
    public static native int shift(String inWav, String outWav, float semitones);

    public static int shift(File in, File out, float semitones) {
        return shift(in.getAbsolutePath(), out.getAbsolutePath(), semitones);
    }
}
