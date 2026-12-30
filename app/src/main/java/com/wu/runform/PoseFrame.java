package com.wu.runform;

/** One analysed camera frame: 33 MediaPipe/BlazePose landmarks in normalized [0,1] upright-image coordinates. */
public class PoseFrame {
    public long t;                 // timestamp, ms (monotonic)
    public final float[] x = new float[33];
    public final float[] y = new float[33];
    public final float[] z = new float[33];
    public final float[] vis = new float[33];
    public int w, h;               // upright image size in pixels

    // landmark indices (BlazePose 33)
    public static final int NOSE = 0;
    public static final int L_SHO = 11, R_SHO = 12;
    public static final int L_ELB = 13, R_ELB = 14;
    public static final int L_WRI = 15, R_WRI = 16;
    public static final int L_HIP = 23, R_HIP = 24;
    public static final int L_KNE = 25, R_KNE = 26;
    public static final int L_ANK = 27, R_ANK = 28;
    public static final int L_HEL = 29, R_HEL = 30;
    public static final int L_TOE = 31, R_TOE = 32;
}
