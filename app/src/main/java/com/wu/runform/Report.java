package com.wu.runform;

import java.util.ArrayList;

/** Result of a running-form analysis. Pure data, no Android dependencies. */
public class Report {
    public int mode;                 // RunMetrics.MODE_SIDE / MODE_FRONT
    public boolean ok;
    public String error;
    public long durationMs;
    public int totalFrames, validFrames, stepCount;

    public float score;
    public String grade = "";
    public String summary = "";
    public String[] dimNames = new String[0];
    public float[] dimScores = new float[0];

    public final ArrayList<Metric> metrics = new ArrayList<>();
    public final ArrayList<String> advice = new ArrayList<>();

    // raw values (used for captions / testing)
    public float cadenceSpm, trunkLeanDeg, verticalOscPct, overstridePct, symmetryPct, contactMs,
            kneeAtContactDeg, kneeFlexMaxDeg, hipFlexMaxDeg, armSwingPct, armSymPct,
            heelPct, midPct, forePct, footStrikeAngleDeg,
            valgusPct, pelvicDropDeg, lateralSwayPct, sideLeanDeg;

    public float[] stepIntervalsMs = new float[0];
    public float[] trendSeries = new float[0];
    public String trendTitle = "";

    public int[] keyFrames = new int[0];
    public String[] keyCaptions = new String[0];

    public static class Metric {
        public String label, valueText, unit, refText, note;
        public int status;           // 0 = 良好, 1 = 注意, 2 = 需改善
        public boolean gauge;
        public float value, gaugeMin, gaugeMax, idealLo, idealHi;
    }
}
