package com.wu.runform;

import java.util.ArrayList;
import java.util.List;

/** JVM self-test for RunMetrics: synthesises a runner and checks the derived metrics. */
public class RunMetricsSelfTest {

    static final int W = 480, H = 640;

    public static void main(String[] args) {
        testSide();
        testFront();
        testBad();
        System.out.println("ALL TESTS PASSED");
    }

    static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
        System.out.println("  ok  " + msg);
    }

    static void testSide() {
        System.out.println("== side view synthetic runner (170 spm, lean 8 deg, overstride) ==");
        List<PoseFrame> frames = synth(true, 170, 8, 0, false, 0, 0);
        Report r = RunMetrics.analyze(frames, RunMetrics.MODE_SIDE);
        check(r.ok, "report ok (err=" + r.error + ")");
        System.out.println("  cadence=" + r.cadenceSpm + " lean=" + r.trunkLeanDeg + " osc=" + r.verticalOscPct
                + "% over=" + r.overstridePct + " contact=" + r.contactMs + " sym=" + r.symmetryPct
                + " kneeC=" + r.kneeAtContactDeg + " heel=" + r.heelPct + " score=" + r.score + " " + r.grade);
        System.out.println("  summary=" + r.summary);
        System.out.println("  advice=" + r.advice);
        System.out.println("  metrics=" + r.metrics.size() + " keyframes=" + r.keyFrames.length + " dims=" + r.dimNames.length);
        check(Math.abs(r.cadenceSpm - 170) < 6, "cadence ~170 (" + r.cadenceSpm + ")");
        check(Math.abs(r.trunkLeanDeg - 8) < 1.5, "trunk lean ~8 (" + r.trunkLeanDeg + ")");
        check(r.verticalOscPct > 3 && r.verticalOscPct < 20, "vertical oscillation plausible (" + r.verticalOscPct + ")");
        check(r.overstridePct > 6, "overstride detected ahead of hip (" + r.overstridePct + ")");
        check(r.symmetryPct > 90, "symmetry > 90 (" + r.symmetryPct + ")");
        check(r.contactMs > 100 && r.contactMs < 400, "contact time plausible (" + r.contactMs + ")");
        check(r.kneeAtContactDeg > 110 && r.kneeAtContactDeg <= 180, "knee angle plausible (" + r.kneeAtContactDeg + ")");
        check(r.heelPct > 90, "heel strike classified (" + r.heelPct + ")");
        check(r.metrics.size() == 11, "11 metrics");
        check(r.stepIntervalsMs.length > 10, "step intervals chart data");
        check(r.trendSeries.length > 10, "trend series data");
        check(r.keyFrames.length == 3, "3 keyframes");
        check(r.keyFrames[0] >= 0 && r.keyFrames[0] < frames.size(), "keyframe index valid");
        check(r.score >= 30 && r.score <= 100, "score range");
    }

    static void testFront() {
        System.out.println("== front view synthetic runner (170 spm, valgus 2.5%, pelvic tilt 4 deg, sway) ==");
        List<PoseFrame> frames = synth(false, 170, 0, 2.5, true, 4, 3);
        Report r = RunMetrics.analyze(frames, RunMetrics.MODE_FRONT);
        check(r.ok, "report ok (err=" + r.error + ")");
        System.out.println("  cadence=" + r.cadenceSpm + " valgus=" + r.valgusPct + " pelvic=" + r.pelvicDropDeg
                + " sway=" + r.lateralSwayPct + " sideLean=" + r.sideLeanDeg + " score=" + r.score + " " + r.grade);
        System.out.println("  advice=" + r.advice);
        check(Math.abs(r.cadenceSpm - 170) < 6, "cadence ~170 (" + r.cadenceSpm + ")");
        check(r.valgusPct > 1.2, "valgus detected (" + r.valgusPct + ")");
        check(Math.abs(r.pelvicDropDeg - 4) < 1.6, "pelvic drop ~4 (" + r.pelvicDropDeg + ")");
        check(r.lateralSwayPct > 0.5, "lateral sway measured (" + r.lateralSwayPct + ")");
        check(r.metrics.size() == 10, "10 front metrics (" + r.metrics.size() + ")");
        check(r.dimNames.length == 6, "6 dims");
    }

    static void testBad() {
        System.out.println("== empty pose sequence ==");
        List<PoseFrame> frames = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            PoseFrame f = new PoseFrame();
            f.t = i * 33L;
            f.w = W; f.h = H;
            frames.add(f);
        }
        Report r = RunMetrics.analyze(frames, RunMetrics.MODE_SIDE);
        check(!r.ok && r.error != null && r.error.length() > 0, "rejects empty sequence: " + r.error);
        List<PoseFrame> few = new ArrayList<>();
        Report r2 = RunMetrics.analyze(few, RunMetrics.MODE_SIDE);
        check(!r2.ok, "rejects empty list: " + r2.error);
    }

    // ------------------------------------------------------------------ synthetic generator
    /**
     * @param sideView  true = side camera, false = front camera
     * @param spm       steps per minute
     * @param leanDeg   forward lean (side view)
     * @param valgusPct knee medial deviation as % of leg length (front view)
     * @param addValgus whether to apply valgus offset
     * @param pelvicTiltDeg static pelvic tilt in front view
     * @param swayPx    lateral hip sway amplitude px
     */
    static List<PoseFrame> synth(boolean sideView, double spm, double leanDeg, double valgusPct,
                                 boolean addValgus, double pelvicTiltDeg, double swayPx) {
        List<PoseFrame> out = new ArrayList<>();
        double fps = 30, dur = 10.0, stepT = 60.0 / spm, cycle = 2 * stepT;
        int n = (int) (dur * fps);
        double legLen = 95, lift = 55, a0 = 16;
        double groundY = 430;
        double pxPerCm = 1.0;
        for (int i = 0; i < n; i++) {
            double t = i / fps;
            PoseFrame f = new PoseFrame();
            f.t = (long) Math.round(t * 1000);
            f.w = W; f.h = H;
            for (int k = 0; k < 33; k++) { f.x[k] = 240f / W; f.y[k] = 300f / H; f.vis[k] = 0.99f; }

            double bounce = 4 * Math.sin(2 * Math.PI * t / stepT);
            double hipCy = groundY - legLen + bounce;
            double hipCx = 240 + swayPx * Math.sin(2 * Math.PI * t / cycle);
            double torsoLen = 110;
            double leanRad = Math.toRadians(leanDeg);
            double shoCx, shoCy;
            if (sideView) {
                shoCx = hipCx + Math.sin(leanRad) * torsoLen;
                shoCy = hipCy - Math.cos(leanRad) * torsoLen;
            } else {
                shoCx = hipCx + Math.tan(Math.toRadians(leanDeg)) * torsoLen;
                shoCy = hipCy - torsoLen;
            }

            // pelvis tilt for front view: left hip lower by dy
            double hipSep = sideView ? 6 : 34;
            double dyPelvis = sideView ? 0 : hipSep * Math.tan(Math.toRadians(pelvicTiltDeg));
            double lHipX = hipCx - hipSep / 2, lHipY = hipCy + dyPelvis / 2;
            double rHipX = hipCx + hipSep / 2, rHipY = hipCy - dyPelvis / 2;

            double shoSep = sideView ? 8 : 40;
            double lShoX = shoCx - shoSep / 2, lShoY = shoCy;
            double rShoX = shoCx + shoSep / 2, rShoY = shoCy;

            double noseX = shoCx + (sideView ? Math.sin(leanRad) * 14 : 0), noseY = shoCy - 24;
            set(f, PoseFrame.NOSE, noseX, noseY);

            set(f, PoseFrame.L_SHO, lShoX, lShoY);
            set(f, PoseFrame.R_SHO, rShoX, rShoY);
            set(f, PoseFrame.L_HIP, lHipX, lHipY);
            set(f, PoseFrame.R_HIP, rHipX, rHipY);

            double[] ph = new double[2];
            ph[0] = (t / cycle) % 1.0;
            ph[1] = (ph[0] + 0.5) % 1.0;
            double sf = 0.28;

            int[] hipI = {PoseFrame.L_HIP, PoseFrame.R_HIP};
            int[] kneI = {PoseFrame.L_KNE, PoseFrame.R_KNE};
            int[] ankI = {PoseFrame.L_ANK, PoseFrame.R_ANK};
            int[] helI = {PoseFrame.L_HEL, PoseFrame.R_HEL};
            int[] toeI = {PoseFrame.L_TOE, PoseFrame.R_TOE};
            int[] shoI = {PoseFrame.L_SHO, PoseFrame.R_SHO};
            int[] elbI = {PoseFrame.L_ELB, PoseFrame.R_ELB};
            int[] wriI = {PoseFrame.L_WRI, PoseFrame.R_WRI};

            for (int s = 0; s < 2; s++) {
                double hx = s == 0 ? lHipX : rHipX, hy = s == 0 ? lHipY : rHipY;
                double ankX, ankY;
                if (sideView) {
                    if (ph[s] < sf) {
                        double u = ph[s] / sf;
                        ankX = hx + (a0 - 2 * a0 * u);
                        ankY = groundY;
                    } else {
                        double u = (ph[s] - sf) / (1 - sf);
                        ankX = hx + (-a0 + 2 * a0 * u);
                        ankY = groundY - lift * Math.sin(Math.PI * u);
                    }
                } else {
                    // front view: feet stay under hips, lift vertically
                    ankX = hx * 0.86 + hipCx * 0.14;
                    if (ph[s] < sf) {
                        ankY = groundY;
                    } else {
                        double u = (ph[s] - sf) / (1 - sf);
                        ankY = groundY - lift * 0.7 * Math.sin(Math.PI * u);
                    }
                }
                double kneX, kneY;
                if (sideView) {
                    kneX = 0.5 * (hx + ankX) + 8;
                    kneY = 0.5 * (hy + ankY);
                } else {
                    kneX = 0.5 * (hx + ankX);
                    kneY = 0.5 * (hy + ankY);
                    if (addValgus) {
                        // shift knee toward body midline (hipCx) by valgusPct% of leg length
                        double inward = Math.signum(hipCx - kneX);
                        kneX += inward * valgusPct / 100.0 * legLen * 2; // doubled: dev measured against hip-ankle line
                    }
                }
                double helX, helY, toeX, toeY;
                if (sideView) {
                    helX = ankX - 9; helY = ankY + 10;
                    toeX = ankX + 26; toeY = ankY + 10 - 6;   // toe up 6px -> ~10 deg heel strike
                } else {
                    helX = ankX - 4; helY = ankY + 8;
                    toeX = ankX + 8; toeY = ankY + 8;
                }
                set(f, hipI[s], hx, hy);
                set(f, kneI[s], kneX, kneY);
                set(f, ankI[s], ankX, ankY);
                set(f, helI[s], helX, helY);
                set(f, toeI[s], toeX, toeY);

                // arms: swing opposite to the same-side leg
                double swing = Math.sin(2 * Math.PI * (t / cycle + (s == 0 ? 0.5 : 0.0)));
                double sx = s == 0 ? lShoX : rShoX, sy = s == 0 ? lShoY : rShoY;
                double dir = sideView ? 1 : (s == 0 ? -1 : 1);
                double elbX = sx + (sideView ? dir * (10 + 8 * swing) : dir * 8);
                double elbY = sy + 42;
                double wriX = elbX + (sideView ? dir * (12 + 14 * swing) : dir * 4);
                double wriY = elbY + 32 + 12 * swing;
                set(f, elbI[s], elbX, elbY);
                set(f, wriI[s], wriX, wriY);
            }
            out.add(f);
        }
        return out;
    }

    static void set(PoseFrame f, int idx, double x, double y) {
        f.x[idx] = (float) (x / W);
        f.y[idx] = (float) (y / H);
        f.vis[idx] = 0.99f;
    }
}
