package com.wu.runform;

import java.util.List;

/** In-process hand-off from the capture screen to the report screen. */
public final class ReportBus {
    public static Report report;
    public static List<PoseFrame> frames;   // analysed frames (same order as jpegs)
    public static List<byte[]> jpegs;       // JPEG thumbnails aligned with frames

    private ReportBus() {
    }

    public static void clear() {
        report = null;
        frames = null;
        jpegs = null;
    }
}
