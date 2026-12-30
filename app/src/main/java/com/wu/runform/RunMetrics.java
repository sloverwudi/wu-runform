package com.wu.runform;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Running-form analyser. Pure Java (no Android imports) so it can be unit-tested on the JVM.
 * Input: pose landmark sequence recorded by the camera. Output: a {@link Report}.
 *
 * All values are ESTIMATES from a single 2D camera; they are meant for training feedback only.
 */
public final class RunMetrics {

    public static final int MODE_SIDE = 0;   // 侧面机位
    public static final int MODE_FRONT = 1;  // 正面/背面机位

    private static final int NOSE = 0, L_SHO = 11, R_SHO = 12, L_ELB = 13, R_ELB = 14,
            L_WRI = 15, R_WRI = 16, L_HIP = 23, R_HIP = 24, L_KNE = 25, R_KNE = 26,
            L_ANK = 27, R_ANK = 28, L_HEL = 29, R_HEL = 30, L_TOE = 31, R_TOE = 32;

    /** per side: 0 SHO, 1 ELB, 2 WRI, 3 HIP, 4 KNE, 5 ANK, 6 HEL, 7 TOE */
    private static final int[][] S = {
            {L_SHO, L_ELB, L_WRI, L_HIP, L_KNE, L_ANK, L_HEL, L_TOE},
            {R_SHO, R_ELB, R_WRI, R_HIP, R_KNE, R_ANK, R_HEL, R_TOE}
    };

    private RunMetrics() {
    }

    private static class Ev {
        double tc;   // centre time ms
        int vi;      // centre index in valid frame arrays
        int startVi; // first frame of the ground-contact run (initial contact)
        int side;    // 0 left, 1 right
        double dur;  // stance duration ms (estimate)
    }

    // =====================================================================================
    public static Report analyze(List<PoseFrame> frames, int mode) {
        Report rep = new Report();
        rep.mode = mode;
        if (frames == null || frames.size() < 10) {
            rep.error = "录制时间太短，请重新拍摄";
            return rep;
        }
        int n0 = frames.size();
        rep.totalFrames = n0;
        rep.durationMs = Math.max(0, frames.get(n0 - 1).t - frames.get(0).t);

        // ---- pass 1: pixel coordinates + per-frame validity
        double[] tAll = new double[n0];
        double[][] xAll = new double[33][n0], yAll = new double[33][n0];
        double[] legAll = new double[n0];
        boolean[] good = new boolean[n0];
        int goodCount = 0;
        for (int i = 0; i < n0; i++) {
            PoseFrame f = frames.get(i);
            tAll[i] = f.t;
            double w = f.w > 0 ? f.w : 1, h = f.h > 0 ? f.h : 1;
            for (int k = 0; k < 33; k++) {
                xAll[k][i] = f.x[k] * w;
                yAll[k][i] = f.y[k] * h;
            }
            double vm = Math.min(Math.min(f.vis[L_SHO], f.vis[R_SHO]),
                    Math.min(Math.min(f.vis[L_HIP], f.vis[R_HIP]),
                            Math.min(Math.min(f.vis[L_KNE], f.vis[R_KNE]),
                                    Math.min(f.vis[L_ANK], f.vis[R_ANK]))));
            double legL = 0.5 * (dist(xAll[L_HIP][i], yAll[L_HIP][i], xAll[L_ANK][i], yAll[L_ANK][i])
                    + dist(xAll[R_HIP][i], yAll[R_HIP][i], xAll[R_ANK][i], yAll[R_ANK][i]));
            legAll[i] = legL;
            boolean g = vm >= 0.35 && legL > 0.05 * h
                    && yAll[L_ANK][i] <= 0.992 * h && yAll[R_ANK][i] <= 0.992 * h
                    && yAll[L_KNE][i] <= 0.988 * h && yAll[R_KNE][i] <= 0.988 * h
                    && yAll[L_SHO][i] >= 0.008 * h && yAll[R_SHO][i] >= 0.008 * h;
            good[i] = g;
            if (g) goodCount++;
        }
        if (goodCount < 15) {
            rep.validFrames = goodCount;
            rep.error = "未检测到完整的人体：请让全身（头顶到脚）入镜、光线充足后重试";
            return rep;
        }
        double[] legGood = new double[goodCount];
        int gi = 0;
        for (int i = 0; i < n0; i++) if (good[i]) legGood[gi++] = legAll[i];
        double L = median(legGood);
        if (L <= 1) {
            rep.validFrames = goodCount;
            rep.error = "人体太小，请靠近镜头一些后重试";
            return rep;
        }

        // ---- compact valid frames (also drop scale outliers)
        int nv = 0;
        int[] orig = new int[n0];
        for (int i = 0; i < n0; i++) {
            if (good[i] && Math.abs(legAll[i] - L) / L <= 0.35) orig[nv++] = i;
            else orig[i] = -1;
        }
        if (nv < 15) {
            rep.validFrames = nv;
            rep.error = "有效画面太少：请保持手机稳定、全身完整入镜";
            return rep;
        }
        rep.validFrames = nv;
        double[] t = new double[nv];
        double[][] x = new double[33][nv], y = new double[33][nv];
        for (int i = 0; i < nv; i++) {
            int o = orig[i];
            t[i] = tAll[o];
            for (int k = 0; k < 33; k++) {
                x[k][i] = xAll[k][o];
                y[k][i] = yAll[k][o];
            }
        }
        // temporal smoothing (±55 ms)
        for (int k = 0; k < 33; k++) {
            x[k] = smoothTime(x[k], t, 55);
            y[k] = smoothTime(y[k], t, 55);
        }

        // derived basics
        double[] hipx = new double[nv], hipy = new double[nv], shox = new double[nv], shoy = new double[nv];
        double[] legLv = new double[nv], torsoLv = new double[nv];
        for (int i = 0; i < nv; i++) {
            hipx[i] = 0.5 * (x[L_HIP][i] + x[R_HIP][i]);
            hipy[i] = 0.5 * (y[L_HIP][i] + y[R_HIP][i]);
            shox[i] = 0.5 * (x[L_SHO][i] + x[R_SHO][i]);
            shoy[i] = 0.5 * (y[L_SHO][i] + y[R_SHO][i]);
            legLv[i] = 0.5 * (dist(x[L_HIP][i], y[L_HIP][i], x[L_ANK][i], y[L_ANK][i])
                    + dist(x[R_HIP][i], y[R_HIP][i], x[R_ANK][i], y[R_ANK][i]));
            torsoLv[i] = dist(shox[i], shoy[i], hipx[i], hipy[i]);
        }
        double LL = median(legLv);          // leg length in px (scale unit)
        double TL = median(torsoLv);        // torso length in px

        // facing: +1 if the runner faces image-right, -1 if image-left
        double vote = 0;
        for (int i = 0; i < nv; i++) {
            double dl = (x[L_TOE][i] - x[L_HEL][i]);
            double dr = (x[R_TOE][i] - x[R_HEL][i]);
            double d = Math.abs(dl) >= Math.abs(dr) ? dl : dr;
            if (Math.abs(d) > 0.12 * TL) vote += Math.signum(d);
        }
        if (Math.abs(vote) < 1) {
            double s = 0;
            for (int i = 0; i < nv; i++) s += (x[NOSE][i] - hipx[i]);
            vote = s;
        }
        int facing = vote >= 0 ? 1 : -1;

        // ---- stance (foot-strike / ground contact) events
        List<Ev> evs = new ArrayList<>();
        evs.addAll(detectStances(y[L_ANK], t, LL, 0));
        evs.addAll(detectStances(y[R_ANK], t, LL, 1));
        Collections.sort(evs, new Comparator<Ev>() {
            @Override
            public int compare(Ev a, Ev b) {
                return Double.compare(a.tc, b.tc);
            }
        });
        // drop near-duplicate events of different sides closer than 110 ms
        List<Ev> filtered = new ArrayList<>();
        for (Ev e : evs) {
            if (!filtered.isEmpty() && e.tc - filtered.get(filtered.size() - 1).tc < 110) continue;
            filtered.add(e);
        }
        evs = filtered;
        rep.stepCount = evs.size();
        if (evs.size() < 4) {
            rep.error = "未识别到连续跑步步伐：请在原地跑或跑步机上持续跑动，并确保双脚全程入镜";
            return rep;
        }

        // ---- cadence + symmetry
        List<Double> ivs = new ArrayList<>();
        double sumL = 0, sumR = 0;
        int cntL = 0, cntR = 0;
        for (int i = 1; i < evs.size(); i++) {
            double d = evs.get(i).tc - evs.get(i - 1).tc;
            if (d >= 190 && d <= 950) {
                ivs.add(d);
                if (evs.get(i).side == 0) { sumL += d; cntL++; }
                else { sumR += d; cntR++; }
            }
        }
        if (ivs.size() < 3) {
            rep.error = "未识别到连续跑步步伐：请保持匀速跑动 10 秒以上再试";
            return rep;
        }
        double[] ivArr = toArr(ivs);
        double medIv = median(ivArr);
        double cadence = 60000.0 / medIv;

        double meanL = cntL > 0 ? sumL / cntL : 0, meanR = cntR > 0 ? sumR / cntR : 0;
        double stepSym = (cntL > 0 && cntR > 0 && meanL + meanR > 0)
                ? 100 * (1 - Math.abs(meanL - meanR) / ((meanL + meanR) / 2)) : 92;

        double cL = 0, cR = 0, cAll = 0;
        int nCL = 0, nCR = 0;
        for (Ev e : evs) {
            cAll += e.dur;
            if (e.side == 0) { cL += e.dur; nCL++; } else { cR += e.dur; nCR++; }
        }
        double contactMs = cAll / evs.size();
        double contactSym = (nCL > 0 && nCR > 0 && cL + cR > 0)
                ? 100 * (1 - Math.abs(cL / nCL - cR / nCR) / ((cL / nCL + cR / nCR) / 2)) : 92;
        double symmetry = clamp(0.6 * stepSym + 0.4 * contactSym, 0, 100);

        // ---- vertical oscillation of the hips (per step, percentile range)
        List<Double> oscList = new ArrayList<>();
        for (int i = 1; i < evs.size(); i++) {
            int a = Math.min(evs.get(i - 1).vi, evs.get(i).vi);
            int b = Math.max(evs.get(i - 1).vi, evs.get(i).vi);
            if (b - a < 2) continue;
            double mn = Double.MAX_VALUE, mx = -Double.MAX_VALUE;
            for (int j = a; j <= b; j++) {
                if (hipy[j] < mn) mn = hipy[j];
                if (hipy[j] > mx) mx = hipy[j];
            }
            oscList.add(mx - mn);
        }
        double oscPx = oscList.isEmpty() ? 0 : median(toArr(oscList));
        double verticalOsc = LL > 0 ? oscPx / LL * 100.0 : 0;

        // ---- trunk lean (deg, + = forward for side view)
        double[] leanAll = new double[nv];
        for (int i = 0; i < nv; i++) {
            double dx = shox[i] - hipx[i];
            double up = hipy[i] - shoy[i];
            leanAll[i] = Math.toDegrees(Math.atan2(dx, Math.max(1, up)));
        }
        double tStart = t[0] + Math.min(800, 0.1 * (t[nv - 1] - t[0]));
        double tEnd = t[nv - 1] - 200;
        double sumLean = 0, sumLean2 = 0;
        int cntLean = 0;
        for (int i = 0; i < nv; i++) {
            if (t[i] < tStart || t[i] > tEnd) continue;
            double v = leanAll[i] * facing;
            sumLean += v;
            sumLean2 += v * v;
            cntLean++;
        }
        double leanMean = cntLean > 0 ? sumLean / cntLean : 0;
        double sideLean = Math.abs(leanMean);           // for front view: lateral trunk tilt
        double trunkLean = leanMean;                    // for side view: forward lean (+)

        // ---- lateral sway (front view)
        double sway = (percentile(hipx, 0.95) - percentile(hipx, 0.05)) / LL * 100.0;

        // ---- foot strike (side view)
        double strikeAngSum = 0, kneeContactSum = 0;
        List<Double> overList = new ArrayList<>();
        int heelCnt = 0, midCnt = 0, foreCnt = 0, strikeValid = 0;
        for (Ev e : evs) {
            int k = e.startVi;
            int k0 = Math.max(0, k - 1), k1 = Math.min(nv - 1, k + 1);
            double angSum = 0;
            int angCnt = 0;
            for (int j = k0; j <= k1; j++) {
                double hy = y[S[e.side][6]][j], ty = y[S[e.side][7]][j];
                double hx = x[S[e.side][6]][j], tx = x[S[e.side][7]][j];
                double a = Math.toDegrees(Math.atan2(hy - ty, Math.max(1e-3, Math.abs(tx - hx))));
                a = clamp(a, -45, 45);
                angSum += a;
                angCnt++;
            }
            double ang = angSum / Math.max(1, angCnt);
            strikeAngSum += ang;
            if (ang >= 8) heelCnt++;
            else if (ang <= -4) foreCnt++;
            else midCnt++;
            strikeValid++;

            double ahead = (x[S[e.side][5]][k] - hipx[k]) * facing;
            overList.add(ahead / LL * 100.0);
            kneeContactSum += angleDeg(x[S[e.side][3]][k], y[S[e.side][3]][k],
                    x[S[e.side][4]][k], y[S[e.side][4]][k],
                    x[S[e.side][5]][k], y[S[e.side][5]][k]);
        }
        double strikeAng = strikeValid > 0 ? strikeAngSum / strikeValid : 0;
        double overstride = overList.isEmpty() ? 0 : median(toArr(overList));
        double kneeContact = strikeValid > 0 ? kneeContactSum / strikeValid : 0;
        double heelPct = 100.0 * heelCnt / Math.max(1, strikeValid);
        double midPct = 100.0 * midCnt / Math.max(1, strikeValid);
        double forePct = 100.0 * foreCnt / Math.max(1, strikeValid);

        // ---- swing metrics: knee flexion, hip flexion, arms
        double[] kneeMin = {180, 180};
        double[] hipMax = {0, 0};
        double[] wriY = new double[nv];
        double[][] elbowAng = new double[2][nv];
        for (int i = 0; i < nv; i++) {
            for (int s = 0; s < 2; s++) {
                double kn = angleDeg(x[S[s][3]][i], y[S[s][3]][i], x[S[s][4]][i], y[S[s][4]][i],
                        x[S[s][5]][i], y[S[s][5]][i]);
                if (kn < kneeMin[s]) kneeMin[s] = kn;
                double hipFlex = 180 - angleDeg(x[S[s][4]][i], y[S[s][4]][i], x[S[s][3]][i], y[S[s][3]][i],
                        x[S[s][0]][i], y[S[s][0]][i]);
                if (hipFlex > hipMax[s]) hipMax[s] = hipFlex;
                elbowAng[s][i] = angleDeg(x[S[s][0]][i], y[S[s][0]][i], x[S[s][1]][i], y[S[s][1]][i],
                        x[S[s][2]][i], y[S[s][2]][i]);
            }
        }
        double kneeFlex = 0.5 * (kneeMin[0] + kneeMin[1]);
        double hipFlex = 0.5 * (hipMax[0] + hipMax[1]);

        double[] armRange = new double[2];
        double[] elbowRange = new double[2];
        for (int s = 0; s < 2; s++) {
            double[] wy = new double[nv];
            for (int i = 0; i < nv; i++) wy[i] = y[S[s][2]][i];
            armRange[s] = (percentile(wy, 0.95) - percentile(wy, 0.05)) / LL * 100.0;
            elbowRange[s] = percentile(elbowAng[s], 0.95) - percentile(elbowAng[s], 0.05);
        }
        double armSwing = 0.5 * (armRange[0] + armRange[1]);
        double armSym = (armRange[0] + armRange[1] > 0.5)
                ? 100 * (1 - Math.abs(armRange[0] - armRange[1]) / ((armRange[0] + armRange[1]) / 2)) : 0;
        elbowRange[0] = percentile(elbowAng[0], 0.95) - percentile(elbowAng[0], 0.05);
        elbowRange[1] = percentile(elbowAng[1], 0.95) - percentile(elbowAng[1], 0.05);

        // ---- front-view metrics: knee valgus & pelvic drop
        List<Double> valList = new ArrayList<>();
        List<Double> dropList = new ArrayList<>();
        for (Ev e : evs) {
            int s = e.side, k = e.startVi;
            double hx = x[S[s][3]][k], hy = y[S[s][3]][k];
            double kx = x[S[s][4]][k], ky = y[S[s][4]][k];
            double ax = x[S[s][5]][k], ay = y[S[s][5]][k];
            double tt = clamp((ky - hy) / Math.max(1e-3, ay - hy), 0.15, 0.85);
            double lineX = hx + (ax - hx) * tt;
            double dev = kx - lineX;
            double medial = dev * Math.signum(hipx[k] - kx);   // + = knee toward midline
            valList.add(medial / LL * 100.0);

            double dxh = x[R_HIP][k] - x[L_HIP][k];
            double dyh = y[L_HIP][k] - y[R_HIP][k];
            double tilt = Math.abs(Math.toDegrees(Math.atan2(dyh, dxh)));
            if (tilt < 28) dropList.add(tilt);
        }
        double valgus = valList.isEmpty() ? 0 : meanOf(valList);
        double pelvicDrop = dropList.isEmpty() ? 0 : meanOf(dropList);

        // ---- scores
        float sCad = (float) band(cadence, 170, 185, 158, 196, 145, 208);
        float sSym = (float) higher(symmetry, 92, 85, 75);
        float sArm = (float) (0.5 * higher(armSym, 90, 82, 70)
                + 0.5 * band(armSwing, 12, 30, 8, 38, 5, 45));
        float sContact = (float) lower(contactMs, 300, 360, 420);
        float sKneeC = (float) band(kneeContact, 150, 170, 135, 178, 120, 180);
        float sKneeFlex = (float) band(kneeFlex, 80, 110, 65, 125, 50, 140);
        float sHipFlex = (float) band(hipFlex, 45, 70, 32, 82, 20, 95);

        float sLean, sOsc, sOver, sUpright, sKnee, sPelvis;
        String[] dimNames;
        float[] dimScores;
        if (mode == MODE_SIDE) {
            sLean = (float) band(trunkLean, 5, 12, 3, 16, 0, 22);
            sOsc = (float) lower(verticalOsc, 8, 11, 14);
            sOver = (float) lower(overstride, 4, 7, 10);
            if (strikeAng > 12 && overstride > 5) sOver = Math.max(30, sOver - 12);
            dimNames = new String[]{"步频", "躯干前倾", "重心起伏", "着地跨步", "左右对称", "摆臂协调"};
            dimScores = new float[]{sCad, sLean, sOsc, sOver, sSym, sArm};
            sUpright = sKnee = sPelvis = 0;
        } else {
            sUpright = (float) lower(Math.abs(sideLean), 3, 6, 10);
            sKnee = (float) band(valgus, -2, 2, -4, 4, -7, 7);
            sPelvis = (float) (0.5 * lower(pelvicDrop, 5, 8, 12) + 0.5 * lower(sway, 4, 7, 10));
            dimNames = new String[]{"步频", "躯干直立", "膝部力线", "骨盆稳定", "左右对称", "摆臂协调"};
            dimScores = new float[]{sCad, sUpright, sKnee, sPelvis, sSym, sArm};
            sLean = sOsc = sOver = 0;
        }
        float scoreSum = 0;
        for (float d : dimScores) scoreSum += d;
        float overall = Math.round(scoreSum / dimScores.length);
        rep.score = overall;
        rep.grade = overall >= 85 ? "优秀" : overall >= 76 ? "良好" : overall >= 60 ? "一般" : "需改善";
        rep.dimNames = dimNames;
        rep.dimScores = dimScores;

        // ---- summary
        String bestName = dimNames[0], worstName = dimNames[0];
        float bestScore = dimScores[0], worstScore = dimScores[0];
        for (int i = 1; i < dimNames.length; i++) {
            if (dimScores[i] > bestScore) { bestScore = dimScores[i]; bestName = dimNames[i]; }
            if (dimScores[i] < worstScore) { worstScore = dimScores[i]; worstName = dimNames[i]; }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("步频 ").append(fmt0(cadence)).append(" 步/分");
        if (mode == MODE_SIDE) {
            sb.append("，前倾 ").append(fmt1(trunkLean)).append("°，触地 ").append(fmt0(contactMs)).append(" ms");
        } else {
            sb.append("，躯干侧倾 ").append(fmt1(sideLean)).append("°");
        }
        sb.append("。");
        if (worstScore < 80) sb.append("优先改善「").append(worstName).append("」，");
        if (bestScore >= 88) sb.append("「").append(bestName).append("」表现最好。");
        else sb.append("整体跑姿结构均衡。");
        rep.summary = sb.toString();

        // ---- keep raw values
        rep.cadenceSpm = (float) cadence;
        rep.trunkLeanDeg = (float) trunkLean;
        rep.verticalOscPct = (float) verticalOsc;
        rep.overstridePct = (float) overstride;
        rep.symmetryPct = (float) symmetry;
        rep.contactMs = (float) contactMs;
        rep.kneeAtContactDeg = (float) kneeContact;
        rep.kneeFlexMaxDeg = (float) kneeFlex;
        rep.hipFlexMaxDeg = (float) hipFlex;
        rep.armSwingPct = (float) armSwing;
        rep.armSymPct = (float) armSym;
        rep.heelPct = (float) heelPct;
        rep.midPct = (float) midPct;
        rep.forePct = (float) forePct;
        rep.footStrikeAngleDeg = (float) strikeAng;
        rep.valgusPct = (float) valgus;
        rep.pelvicDropDeg = (float) pelvicDrop;
        rep.lateralSwayPct = (float) sway;
        rep.sideLeanDeg = (float) sideLean;

        // ---- metric list
        if (mode == MODE_SIDE) {
            addMetric(rep, "步频", fmt0(cadence), "步/分", "170–185 步/分", st(sCad),
                    "每分钟落脚步数（本次共 " + evs.size() + " 步）", true, (float) cadence, 120, 220, 170, 185);
            addMetric(rep, "触地时间", fmt0(contactMs), "ms", "≤300 ms", st(sContact),
                    "估算：脚触地到离地的时间（左 " + fmt0(nCL > 0 ? cL / nCL : contactMs)
                            + " / 右 " + fmt0(nCR > 0 ? cR / nCR : contactMs) + " ms）",
                    true, (float) contactMs, 120, 450, 120, 300);
            addMetric(rep, "躯干前倾", fmt1(trunkLean), "°", "5–12° 前倾", st(sLean),
                    "肩中点与髋中点的连线，相对竖直方向的夹角", true, (float) trunkLean, 0, 25, 5, 12);
            addMetric(rep, "重心起伏", fmt1(verticalOsc), "% 腿长", "≤8% 腿长", st(sOsc),
                    "跑步时髋部上下振幅 ÷ 腿长", true, (float) verticalOsc, 0, 16, 0, 8);
            addMetric(rep, "着地跨步", fmt1(overstride), "% 腿长", "≤5% 腿长", st(sOver),
                    "触地瞬间脚踝在髋前方的距离（正=落点在髋前，负=落点在髋后）",
                    true, (float) overstride, -8, 16, -4, 5);
            String dom = heelPct >= midPct && heelPct >= forePct ? "足跟为主"
                    : forePct >= midPct ? "前掌为主" : "中足为主";
            int strikeStatus = heelPct < 55 ? 0 : heelPct < 80 ? 1 : 2;
            addMetric(rep, "着地方式", dom, "", "中足 / 前掌更省力", strikeStatus,
                    "足跟 " + fmt0(heelPct) + "% · 中足 " + fmt0(midPct) + "% · 前掌 " + fmt0(forePct)
                            + "% · 着地角 " + (strikeAng >= 0 ? "+" : "") + fmt1(strikeAng) + "°（正=脚尖上翘）",
                    false, 0, 0, 0, 0, 0);
            addMetric(rep, "触地膝角", fmt0(kneeContact), "°", "150–170°", st(sKneeC),
                    "脚落地瞬间膝关节的屈曲角度", true, (float) kneeContact, 120, 180, 150, 170);
            addMetric(rep, "摆动屈膝", fmt0(kneeFlex), "°", "80–110°", st(sKneeFlex),
                    "摆动腿折叠到最紧时的膝角（越小=后撩越多）", true, (float) kneeFlex, 50, 140, 80, 110);
            addMetric(rep, "抬腿髋屈", fmt0(hipFlex), "°", "45–70°", st(sHipFlex),
                    "摆动腿抬到最高时，大腿相对躯干抬起角度", true, (float) hipFlex, 20, 100, 45, 70);
            addMetric(rep, "左右对称", fmt0(symmetry), "%", "≥92%", st(sSym),
                    "左右步时差 + 左右触地时间差 综合", true, (float) symmetry, 60, 100, 92, 100);
            addMetric(rep, "摆臂幅度", fmt1(armSwing), "% 腿长", "15–30% 腿长", st(sArm),
                    "手腕上下摆幅；左 " + fmt1(armRange[0]) + "% · 右 " + fmt1(armRange[1])
                            + "% · 摆臂对称 " + fmt0(armSym) + "% · 肘角变化 " + fmt0(0.5 * (elbowRange[0] + elbowRange[1])) + "°",
                    true, (float) armSwing, 0, 45, 15, 30);
        } else {
            addMetric(rep, "步频", fmt0(cadence), "步/分", "170–185 步/分", st(sCad),
                    "每分钟落脚步数（本次共 " + evs.size() + " 步）", true, (float) cadence, 120, 220, 170, 185);
            addMetric(rep, "触地时间", fmt0(contactMs), "ms", "≤300 ms", st(sContact),
                    "估算：脚触地到离地的时间（左 " + fmt0(nCL > 0 ? cL / nCL : contactMs)
                            + " / 右 " + fmt0(nCR > 0 ? cR / nCR : contactMs) + " ms）",
                    true, (float) contactMs, 120, 450, 120, 300);
            addMetric(rep, "躯干侧倾", fmt1(sideLean), "°", "≤3°", st(sUpright),
                    "肩中点相对髋部连线，偏离竖直方向的角度", true, (float) sideLean, 0, 12, 0, 3);
            addMetric(rep, "膝内扣", fmt1(valgus), "% 腿长", "≤2% 腿长", st(sKnee),
                    "支撑期膝盖相对髋-踝连线的内侧偏移（正=内扣，负=外展）", true, (float) valgus, -8, 10, -2, 2);
            addMetric(rep, "骨盆倾斜", fmt1(pelvicDrop), "°", "≤5°", st(sPelvis),
                    "单腿支撑时，两侧髋连线相对水平面的倾角", true, (float) pelvicDrop, 0, 20, 0, 5);
            addMetric(rep, "左右晃动", fmt1(sway), "% 腿长", "≤4% 腿长", st(sPelvis),
                    "跑动中骨盆左右摆动的总幅度 ÷ 腿长", true, (float) sway, 0, 12, 0, 4);
            addMetric(rep, "触地膝角", fmt0(kneeContact), "°", "150–170°", st(sKneeC),
                    "脚落地瞬间膝关节的屈曲角度", true, (float) kneeContact, 120, 180, 150, 170);
            addMetric(rep, "抬腿髋屈", fmt0(hipFlex), "°", "45–70°", st(sHipFlex),
                    "摆动腿抬到最高时，大腿相对躯干抬起角度", true, (float) hipFlex, 20, 100, 45, 70);
            addMetric(rep, "左右对称", fmt0(symmetry), "%", "≥92%", st(sSym),
                    "左右步时差 + 左右触地时间差 综合", true, (float) symmetry, 60, 100, 92, 100);
            addMetric(rep, "摆臂幅度", fmt1(armSwing), "% 腿长", "15–30% 腿长", st(sArm),
                    "手腕上下摆幅；左 " + fmt1(armRange[0]) + "% · 右 " + fmt1(armRange[1])
                            + "% · 摆臂对称 " + fmt0(armSym) + "%",
                    true, (float) armSwing, 0, 45, 15, 30);
        }

        // ---- step intervals chart + trend series
        rep.stepIntervalsMs = new float[ivArr.length];
        for (int i = 0; i < ivArr.length; i++) rep.stepIntervalsMs[i] = (float) ivArr[i];
        rep.trendTitle = mode == MODE_SIDE ? "躯干前倾变化 (°)" : "骨盆左右偏移 (% 腿长)";
        rep.trendSeries = downsampleSeries(mode == MODE_SIDE ? leanAllFacing(leanAll, facing)
                : lateralSeries(hipx, hipy, shoy, shox, LL, facing), t, 180);

        // ---- key frames (indices into the ORIGINAL frame list)
        Ev evL = null, evR = null;
        double targetL = 0.5 * (evs.get(0).tc + evs.get(evs.size() - 1).tc);
        for (Ev e : evs) {
            if (e.side == 0 && (evL == null || Math.abs(e.tc - targetL) < Math.abs(evL.tc - targetL))) evL = e;
            if (e.side == 1 && (evR == null || Math.abs(e.tc - targetL) < Math.abs(evR.tc - targetL))) evR = e;
        }
        int peakIdx = 0;
        double peakVal = -1;
        for (int i = 0; i < nv; i++) {
            double hf = 0;
            for (int s = 0; s < 2; s++) {
                double v = 180 - angleDeg(x[S[s][4]][i], y[S[s][4]][i], x[S[s][3]][i], y[S[s][3]][i],
                        x[S[s][0]][i], y[S[s][0]][i]);
                if (v > hf) hf = v;
            }
            if (hf > peakVal) { peakVal = hf; peakIdx = i; }
        }
        List<Integer> kfi = new ArrayList<>();
        List<String> kfc = new ArrayList<>();
        if (evL != null) {
            int kkL = evL.startVi;
            kfi.add(orig[kkL]);
            kfc.add(mode == MODE_SIDE
                    ? "左脚触地 · 膝角 " + fmt0(angleDeg(x[L_HIP][kkL], y[L_HIP][kkL], x[L_KNE][kkL], y[L_KNE][kkL], x[L_ANK][kkL], y[L_ANK][kkL])) + "°"
                    : "左脚支撑 · 膝偏 " + fmt1(valgus) + "%");
        }
        if (evR != null) {
            int kkR = evR.startVi;
            kfi.add(orig[kkR]);
            kfc.add(mode == MODE_SIDE
                    ? "右脚触地 · 膝角 " + fmt0(angleDeg(x[R_HIP][kkR], y[R_HIP][kkR], x[R_KNE][kkR], y[R_KNE][kkR], x[R_ANK][kkR], y[R_ANK][kkR])) + "°"
                    : "右脚支撑 · 膝偏 " + fmt1(valgus) + "%");
        }
        kfi.add(orig[peakIdx]);
        kfc.add("最大抬腿 · 髋屈 " + fmt0(peakVal) + "°");
        if (kfi.size() < 2) {
            kfi.clear(); kfc.clear();
            for (int q = 1; q <= 3; q++) {
                int vi = (int) Math.round(nv * q / 4.0);
                vi = clamp(vi, 0, nv - 1);
                kfi.add(orig[vi]);
                kfc.add("动作采样 " + q);
            }
        }
        rep.keyFrames = new int[kfi.size()];
        rep.keyCaptions = kfc.toArray(new String[0]);
        for (int i = 0; i < kfi.size(); i++) rep.keyFrames[i] = kfi.get(i);

        // ---- advice
        buildAdvice(rep, mode, cadence, contactMs, trunkLean, sideLean, verticalOsc, overstride, strikeAng,
                heelPct, midPct, forePct, symmetry, armSwing, armSym, kneeContact, kneeFlex, hipFlex,
                valgus, pelvicDrop, sway, evs.size());
        rep.ok = true;
        return rep;
    }

    // ===================================================================================== stance detection
    private static List<Ev> detectStances(double[] ankY, double[] vt, double LL, int side) {
        int nv = ankY.length;
        List<Ev> out = new ArrayList<>();
        if (nv < 3) return out;
        double[] a = smoothTime(ankY, vt, 45);
        double ground = percentile(a, 0.92);
        double thr = ground - 0.09 * LL;
        double avgDt = Math.max(12, Math.min(80, (vt[nv - 1] - vt[0]) / (nv - 1)));

        // contiguous runs near the ground line (y large = low on screen)
        int i = 0;
        while (i < nv) {
            if (a[i] < thr) { i++; continue; }
            int j = i;
            while (j + 1 < nv && vt[j + 1] - vt[j] <= 170 && a[j + 1] >= thr) j++;
            double dur = vt[j] - vt[i] + avgDt;
            if (dur >= 45 && dur <= 650) {
                Ev e = new Ev();
                e.vi = (i + j) / 2;
                e.startVi = i;
                e.tc = 0.5 * (vt[i] + vt[j]);
                e.side = side;
                e.dur = dur;
                if (!out.isEmpty() && e.tc - out.get(out.size() - 1).tc < 200) {
                    if (e.dur > out.get(out.size() - 1).dur) out.set(out.size() - 1, e);
                } else {
                    out.add(e);
                }
            }
            i = j + 1;
        }
        if (out.size() < 3) {
            // fallback: local maxima (lowest points) of the ankle curve
            out.clear();
            List<Ev> cand = new ArrayList<>();
            for (i = 0; i < nv; i++) {
                boolean isMax = true;
                for (int j = i - 1; j >= 0 && vt[i] - vt[j] <= 110; j--) if (a[j] > a[i]) { isMax = false; break; }
                if (isMax) for (int j = i + 1; j < nv && vt[j] - vt[i] <= 110; j++) if (a[j] > a[i]) { isMax = false; break; }
                if (!isMax || a[i] < ground - 0.3 * LL) continue;
                Ev e = new Ev();
                e.vi = i;
                e.startVi = i;
                e.tc = vt[i];
                e.side = side;
                e.dur = avgDt * 3;
                cand.add(e);
            }
            for (Ev e : cand) {
                if (!out.isEmpty() && e.tc - out.get(out.size() - 1).tc < 230) {
                    if (a[e.vi] > a[out.get(out.size() - 1).vi]) out.set(out.size() - 1, e);
                } else {
                    out.add(e);
                }
            }
        }
        return out;
    }

    // ===================================================================================== advice
    private static void buildAdvice(Report rep, int mode, double cadence, double contact, double lean, double sideLean,
                                    double osc, double over, double strikeAng, double heelPct, double midPct,
                                    double forePct, double sym, double armSwing, double armSym, double kneeContact,
                                    double kneeFlex, double hipFlex, double valgus, double pelvicDrop, double sway,
                                    int steps) {
        ArrayList<String> ad = rep.advice;
        if (cadence < 165) {
            ad.add("步频偏低（" + fmt0(cadence) + " 步/分）：先把步频提到 170–180，缩小步幅、加快摆腿；可以跟 175 BPM 的节拍器跑。");
        } else if (cadence > 190) {
            ad.add("步频偏快（" + fmt0(cadence) + " 步/分）：确认不是刻意小碎步，保持自然放松的节奏即可。");
        }
        if (mode == MODE_SIDE) {
            if (lean < 4) ad.add("躯干偏直立（前倾 " + fmt1(lean) + "°）：从脚踝整体微微前倾 5–10°，让重力帮你向前，而不是只靠腿蹬。");
            else if (lean > 14) ad.add("前倾偏大（" + fmt1(lean) + "°）：注意是从脚踝整体前倾、收紧核心，不要弯腰塌腰。");
            if (osc > 10) ad.add("上下起伏偏大（" + fmt1(osc) + "% 腿长）：提高步频、减少向上蹬跳，想象把力量向前送而不是向上跳。");
            if (over > 7) ad.add("落点偏前、跨步偏大（踝在髋前 " + fmt1(over) + "% 腿长）：缩小步幅、提高步频，让脚落在身体正下方附近，减少刹车效应。");
            if (heelPct >= 60 && over > 4) ad.add("偏足跟先着地（足跟占 " + fmt0(heelPct) + "%）：落地时尝试过渡到中足着地，声音更轻、膝踝压力更小。");
        } else {
            if (sideLean > 4) ad.add("躯干向一侧倾斜（" + fmt1(sideLean) + "°）：跑动时保持肩膀水平，收紧核心，留意摆臂是否一侧过大。");
            if (valgus > 3) ad.add("落地膝盖有内扣趋势（" + fmt1(valgus) + "% 腿长）：加强臀中肌（蚌式开合、侧抬腿、单腿硬拉），落地时膝盖对准第二脚趾方向。");
            else if (valgus < -3) ad.add("膝盖有向外展开趋势（" + fmt1(valgus) + "% 腿长）：注意落地时膝盖对准脚尖方向，避免外撇。");
            if (pelvicDrop > 6) ad.add("单腿支撑时骨盆下沉（" + fmt1(pelvicDrop) + "°）：臀中肌控制不足，加入侧桥、单腿站立等稳定训练。");
            if (sway > 5) ad.add("身体左右晃动偏大（" + fmt1(sway) + "% 腿长）：适当收窄步宽、收紧核心，提高步频会让轨迹更直。");
        }
        if (contact > 300) ad.add("触地时间偏长（约 " + fmt0(contact) + " ms）：小幅提高步频、减少在支撑期的停留，落地后快速拉起。");
        if (sym < 88) ad.add("左右不太对称（对称度 " + fmt0(sym) + "%）：检查左右步幅、摆臂是否一致，留意是否有单侧疲劳或旧伤。");
        if (kneeFlex < 70) ad.add("后撩折叠不足（摆动屈膝 " + fmt0(kneeFlex) + "°）：摆动腿放松，让脚跟自然向臀部折叠，更省力。");
        if (hipFlex < 38) ad.add("抬腿偏低（髋屈 " + fmt0(hipFlex) + "°）：加强髂腰肌，摆腿时膝盖稍微多抬一点。");
        if (armSwing < 12) ad.add("摆臂幅度偏小（" + fmt1(armSwing) + "% 腿长）：手臂前后自然摆动，肘关节约 90°，带动节奏。");
        else if (armSym < 82) ad.add("左右摆臂不对称（对称度 " + fmt0(armSym) + "%）：放松肩膀，两侧手臂摆幅尽量一致。");
        if (ad.isEmpty()) {
            ad.add("整体跑姿结构不错：步频、前倾和着地位置都在推荐范围内，继续保持，每周复测一次观察变化。");
        }
        if (ad.size() > 7) ad.subList(7, ad.size()).clear();
        ad.add("以上为单摄像头 2D 估算，仅供训练参考，非医疗诊断；如有疼痛请咨询专业人士。");
    }

    // ===================================================================================== scoring helpers
    /** Piecewise score: 100 inside [bestLo,bestHi], 75..100 inside [okLo,okHi], 40..75 inside [badLo,badHi], else 30. */
    static double band(double v, double bestLo, double bestHi, double okLo, double okHi, double badLo, double badHi) {
        if (v >= bestLo && v <= bestHi) return 100;
        if (v < bestLo) {
            if (v >= okLo) return 75 + 25 * (v - okLo) / Math.max(1e-6, bestLo - okLo);
            if (v >= badLo) return 40 + 35 * (v - badLo) / Math.max(1e-6, okLo - badLo);
            return 30;
        }
        if (v <= okHi) return 100 - 25 * (v - bestHi) / Math.max(1e-6, okHi - bestHi);
        if (v <= badHi) return 75 - 35 * (v - okHi) / Math.max(1e-6, badHi - okHi);
        return 30;
    }

    /** Lower is better. */
    static double lower(double v, double goodMax, double okMax, double badMax) {
        if (v <= goodMax) return 100;
        if (v <= okMax) return 100 - 25 * (v - goodMax) / Math.max(1e-6, okMax - goodMax);
        if (v <= badMax) return 75 - 35 * (v - okMax) / Math.max(1e-6, badMax - okMax);
        return 30;
    }

    /** Higher is better. */
    static double higher(double v, double goodMin, double okMin, double badMin) {
        if (v >= goodMin) return 100;
        if (v >= okMin) return 100 - 25 * (goodMin - v) / Math.max(1e-6, goodMin - okMin);
        if (v >= badMin) return 75 - 35 * (okMin - v) / Math.max(1e-6, okMin - badMin);
        return 30;
    }

    private static int st(double subScore) {
        return subScore >= 85 ? 0 : subScore >= 65 ? 1 : 2;
    }

    private static void addMetric(Report rep, String label, String valueText, String unit, String ref,
                                  int status, String note, boolean gauge, float value, float gMin, float gMax,
                                  float idealLo, float idealHi) {
        Report.Metric m = new Report.Metric();
        m.label = label;
        m.valueText = valueText;
        m.unit = unit;
        m.refText = ref;
        m.status = status;
        m.note = note;
        m.gauge = gauge;
        m.value = value;
        m.gaugeMin = gMin;
        m.gaugeMax = gMax;
        m.idealLo = idealLo;
        m.idealHi = idealHi;
        rep.metrics.add(m);
    }

    // ===================================================================================== math / signal helpers
    private static double[] leanAllFacing(double[] leanAll, int facing) {
        double[] out = new double[leanAll.length];
        for (int i = 0; i < leanAll.length; i++) out[i] = leanAll[i] * facing;
        return out;
    }

    private static double[] lateralSeries(double[] hipx, double[] hipy, double[] shoy, double[] shox, double LL, int facing) {
        double mean = 0;
        for (double v : hipx) mean += v;
        mean /= Math.max(1, hipx.length);
        double[] out = new double[hipx.length];
        for (int i = 0; i < hipx.length; i++) out[i] = (hipx[i] - mean) * facing / LL * 100.0;
        return out;
    }

    private static float[] downsampleSeries(double[] src, double[] t, int maxPoints) {
        int n = src.length;
        if (n == 0) return new float[0];
        int step = Math.max(1, (int) Math.ceil(n / (double) maxPoints));
        int m = (n + step - 1) / step;
        float[] out = new float[m];
        for (int i = 0; i < m; i++) out[i] = (float) src[Math.min(n - 1, i * step)];
        return out;
    }

    private static double[] smoothTime(double[] a, double[] t, double winMs) {
        int n = a.length;
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double s = a[i];
            int c = 1;
            for (int j = i - 1; j >= 0 && t[i] - t[j] <= winMs; j--) { s += a[j]; c++; }
            for (int j = i + 1; j < n && t[j] - t[i] <= winMs; j++) { s += a[j]; c++; }
            out[i] = s / c;
        }
        return out;
    }

    private static double dist(double x1, double y1, double x2, double y2) {
        double dx = x2 - x1, dy = y2 - y1;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /** Angle ABC (at B) in degrees, 0..180. */
    static double angleDeg(double ax, double ay, double bx, double by, double cx, double cy) {
        double v1x = ax - bx, v1y = ay - by;
        double v2x = cx - bx, v2y = cy - by;
        double cross = v1x * v2y - v1y * v2x;
        double dot = v1x * v2x + v1y * v2y;
        return Math.toDegrees(Math.atan2(Math.abs(cross), dot));
    }

    private static double percentile(double[] v, double p) {
        if (v == null || v.length == 0) return 0;
        double[] c = v.clone();
        Arrays.sort(c);
        double idx = p * (c.length - 1);
        int lo = (int) Math.floor(idx), hi = (int) Math.ceil(idx);
        if (hi >= c.length) hi = c.length - 1;
        return c[lo] + (c[hi] - c[lo]) * (idx - lo);
    }

    private static double median(double[] v) {
        return percentile(v, 0.5);
    }

    private static double meanOf(List<Double> v) {
        double s = 0;
        for (double d : v) s += d;
        return v.isEmpty() ? 0 : s / v.size();
    }

    private static double[] toArr(List<Double> v) {
        double[] a = new double[v.size()];
        for (int i = 0; i < a.length; i++) a[i] = v.get(i);
        return a;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    static String fmt0(double v) {
        return String.format(Locale.CHINA, "%.0f", v);
    }

    static String fmt1(double v) {
        return String.format(Locale.CHINA, "%.1f", v);
    }
}
