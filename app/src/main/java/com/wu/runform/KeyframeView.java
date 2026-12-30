package com.wu.runform;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** A key-frame thumbnail (JPEG decoded) with the recorded skeleton redrawn over it and a caption. */
public class KeyframeView extends View {

    private Bitmap bmp;
    private PoseFrame pose;
    private String caption = "";

    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint bg = new Paint();
    private final Paint clip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint capBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint capTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boneL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boneR = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boneT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint joint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final RectF rr = new RectF();
    private final Path clipPath = new Path();
    private float d;

    private static final int[][] SIDE_L = {
            {11, 13}, {13, 15}, {11, 23}, {23, 25}, {25, 27}, {27, 29}, {29, 31}, {27, 31}
    };
    private static final int[][] SIDE_R = {
            {12, 14}, {14, 16}, {12, 24}, {24, 26}, {26, 28}, {28, 30}, {30, 32}, {28, 32}
    };

    public KeyframeView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        bg.setColor(0xFF0A1220);
        clip.setStyle(Paint.Style.STROKE);
        clip.setStrokeWidth(1.2f * d);
        clip.setColor(Ui.LINE);
        capBg.setColor(0xCC0B1220);
        capTxt.setColor(Ui.TEXT);
        capTxt.setTextAlign(Paint.Align.CENTER);
        capTxt.setTextSize(10.5f * d);
        capTxt.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        boneL.setColor(Ui.CYAN);
        boneL.setStyle(Paint.Style.STROKE);
        boneL.setStrokeWidth(1.6f * d);
        boneL.setStrokeCap(Paint.Cap.ROUND);
        boneR.setColor(Ui.LIME);
        boneR.setStyle(Paint.Style.STROKE);
        boneR.setStrokeWidth(1.6f * d);
        boneR.setStrokeCap(Paint.Cap.ROUND);
        boneT.setColor(0xFFEAF2FF);
        boneT.setStyle(Paint.Style.STROKE);
        boneT.setStrokeWidth(1.4f * d);
        boneT.setStrokeCap(Paint.Cap.ROUND);
        joint.setStyle(Paint.Style.FILL);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public void setData(Bitmap b, PoseFrame p, String c) {
        bmp = b;
        pose = p;
        caption = c == null ? "" : c;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float rad = 10 * d;
        rr.set(0, 0, w, h);
        clipPath.reset();
        clipPath.addRoundRect(rr, rad, rad, Path.Direction.CW);
        c.save();
        c.clipPath(clipPath);
        c.drawRoundRect(rr, rad, rad, bg);

        if (bmp != null && !bmp.isRecycled()) {
            // fit centre
            float sc = Math.min(w / bmp.getWidth(), h / bmp.getHeight());
            float dw = bmp.getWidth() * sc, dh = bmp.getHeight() * sc;
            float dx = (w - dw) * 0.5f, dy = (h - dh) * 0.5f;
            dst.set(dx, dy, dx + dw, dy + dh);
            c.drawBitmap(bmp, null, dst, bmpPaint);

            if (pose != null) {
                drawSkeleton(c, pose, dst.left, dst.top, dst.width(), dst.height());
            }
        }

        // caption strip at bottom
        if (!caption.isEmpty()) {
            float ch = 15.5f * d;
            c.drawRect(0, h - ch, w, h, capBg);
            c.drawText(caption, w * 0.5f, h - 5 * d, capTxt);
        }
        c.restore();
        c.drawRoundRect(rr, rad, rad, clip);
    }

    private void drawSkeleton(Canvas c, PoseFrame f, float ox, float oy, float w, float h) {
        float sx = 0.5f * (px(f, 11, w) + px(f, 12, w)) + ox, sy = 0.5f * (py(f, 11, h) + py(f, 12, h)) + oy;
        float hx = 0.5f * (px(f, 23, w) + px(f, 24, w)) + ox, hy = 0.5f * (py(f, 23, h) + py(f, 24, h)) + oy;
        c.drawLine(px(f, 11, w) + ox, py(f, 11, h) + oy, px(f, 12, w) + ox, py(f, 12, h) + oy, boneT);
        c.drawLine(px(f, 23, w) + ox, py(f, 23, h) + oy, px(f, 24, w) + ox, py(f, 24, h) + oy, boneT);
        c.drawLine(sx, sy, hx, hy, boneT);
        c.drawLine(sx, sy, px(f, 0, w) + ox, py(f, 0, h) + oy, boneT);
        for (int[] cn : SIDE_L) c.drawLine(px(f, cn[0], w) + ox, py(f, cn[0], h) + oy, px(f, cn[1], w) + ox, py(f, cn[1], h) + oy, boneL);
        for (int[] cn : SIDE_R) c.drawLine(px(f, cn[0], w) + ox, py(f, cn[0], h) + oy, px(f, cn[1], w) + ox, py(f, cn[1], h) + oy, boneR);
        joint.setColor(Ui.CYAN);
        int[] jl = {11, 13, 15, 23, 25, 27, 29, 31};
        for (int k : jl) c.drawCircle(px(f, k, w) + ox, py(f, k, h) + oy, 2.4f * d, joint);
        joint.setColor(Ui.LIME);
        int[] jr = {12, 14, 16, 24, 26, 28, 30, 32};
        for (int k : jr) c.drawCircle(px(f, k, w) + ox, py(f, k, h) + oy, 2.4f * d, joint);
        joint.setColor(0xFFEAF2FF);
        c.drawCircle(px(f, 0, w) + ox, py(f, 0, h) + oy, 2.8f * d, joint);
    }

    private static float px(PoseFrame f, int k, float w) {
        return f.x[k] * w;
    }

    private static float py(PoseFrame f, int k, float h) {
        return f.y[k] * h;
    }
}
