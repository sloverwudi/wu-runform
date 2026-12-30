package com.wu.runform;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Live pose overlay: draws the 33-point skeleton (sport style) on top of the camera preview. */
public class SkeletonOverlayView extends View {

    private PoseFrame frame;
    private boolean recording;

    private final Paint boneL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boneR = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boneT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint joint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path groundPath = new Path();

    private static final int[][] SIDE_CONN = {
            {11, 13}, {13, 15}, {11, 23}, {23, 25}, {25, 27}, {27, 29}, {29, 31}, {27, 31}
    };
    private static final int[][] SIDE_R_CONN = {
            {12, 14}, {14, 16}, {12, 24}, {24, 26}, {26, 28}, {28, 30}, {30, 32}, {28, 32}
    };
    private static final int[] JOINTS_L = {11, 13, 15, 23, 25, 27, 29, 31};
    private static final int[] JOINTS_R = {12, 14, 16, 24, 26, 28, 30, 32};

    public SkeletonOverlayView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        float d = c.getResources().getDisplayMetrics().density;
        boneL.setColor(0xFF35E0D0);
        boneL.setStrokeWidth(2.6f * d);
        boneL.setStyle(Paint.Style.STROKE);
        boneL.setStrokeCap(Paint.Cap.ROUND);
        boneL.setAlpha(230);

        boneR.setColor(0xFFC8FF4D);
        boneR.setStrokeWidth(2.6f * d);
        boneR.setStyle(Paint.Style.STROKE);
        boneR.setStrokeCap(Paint.Cap.ROUND);
        boneR.setAlpha(230);

        boneT.setColor(0xFFEAF2FF);
        boneT.setStrokeWidth(2.2f * d);
        boneT.setStyle(Paint.Style.STROKE);
        boneT.setStrokeCap(Paint.Cap.ROUND);
        boneT.setAlpha(200);

        halo.setStyle(Paint.Style.FILL);

        joint.setStyle(Paint.Style.FILL);

        ground.setStyle(Paint.Style.STROKE);
        ground.setStrokeWidth(1.5f * d);
        ground.setColor(0xFFC8FF4D);
        ground.setAlpha(90);
    }

    public void setFrame(PoseFrame f) {
        this.frame = f;
        invalidate();
    }

    public void setRecording(boolean rec) {
        this.recording = rec;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        PoseFrame f = frame;
        if (f == null) return;
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        // subtle ground line under the lowest foot
        float footY = Math.max(py(f, PoseFrame.L_ANK, h), py(f, PoseFrame.R_ANK, h));
        groundPath.reset();
        groundPath.moveTo(w * 0.06f, footY + 6);
        groundPath.lineTo(w * 0.94f, footY + 6);
        c.drawPath(groundPath, ground);

        // torso
        float sx = 0.5f * (px(f, 11, w) + px(f, 12, w)), sy = 0.5f * (py(f, 11, h) + py(f, 12, h));
        float hx = 0.5f * (px(f, 23, w) + px(f, 24, w)), hy = 0.5f * (py(f, 23, h) + py(f, 24, h));
        c.drawLine(px(f, 11, w), py(f, 11, h), px(f, 12, w), py(f, 12, h), boneT);
        c.drawLine(px(f, 23, w), py(f, 23, h), px(f, 24, w), py(f, 24, h), boneT);
        c.drawLine(sx, sy, hx, hy, boneT);
        c.drawLine(sx, sy, px(f, 0, w), py(f, 0, h), boneT);

        for (int[] cn : SIDE_CONN) c.drawLine(px(f, cn[0], w), py(f, cn[0], h), px(f, cn[1], w), py(f, cn[1], h), boneL);
        for (int[] cn : SIDE_R_CONN) c.drawLine(px(f, cn[0], w), py(f, cn[0], h), px(f, cn[1], w), py(f, cn[1], h), boneR);

        // joints with glow
        float d = getResources().getDisplayMetrics().density;
        drawJoints(c, f, JOINTS_L, w, h, 0xFF35E0D0, d);
        drawJoints(c, f, JOINTS_R, w, h, 0xFFC8FF4D, d);

        // head
        halo.setColor(0x33EAF2FF);
        c.drawCircle(px(f, 0, w), py(f, 0, h) - 6 * d, 16 * d, halo);
        joint.setColor(0xFFEAF2FF);
        c.drawCircle(px(f, 0, w), py(f, 0, h), 4 * d, joint);
    }

    private void drawJoints(Canvas c, PoseFrame f, int[] idx, float w, float h, int color, float d) {
        halo.setColor((color & 0x00FFFFFF) | 0x44000000);
        for (int k : idx) {
            float x = px(f, k, w), y = py(f, k, h);
            c.drawCircle(x, y, 11 * d, halo);
        }
        joint.setColor(color);
        for (int k : idx) {
            float x = px(f, k, w), y = py(f, k, h);
            c.drawCircle(x, y, 4.2f * d, joint);
        }
        joint.setColor(0xFFFFFFFF);
        for (int k : idx) {
            float x = px(f, k, w), y = py(f, k, h);
            c.drawCircle(x, y, 1.4f * d, joint);
        }
    }

    private static float px(PoseFrame f, int k, float w) {
        return f.x[k] * w;
    }

    private static float py(PoseFrame f, int k, float h) {
        return f.y[k] * h;
    }
}
