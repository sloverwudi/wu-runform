package com.wu.runform;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;

/** Six-axis radar chart for dimension scores (0–100). */
public class RadarChartView extends View {

    private String[] names = new String[0];
    private float[] scores = new float[0];

    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint good = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axis = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint polyFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint polyLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelSub = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float d;

    public RadarChartView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(1 * d);
        grid.setColor(0xFF24334F);
        gridFill.setStyle(Paint.Style.FILL);
        gridFill.setColor(0x0FFFFFFF);

        good.setStyle(Paint.Style.STROKE);
        good.setStrokeWidth(1.2f * d);
        good.setColor(0x99C8FF4D);

        axis.setStyle(Paint.Style.STROKE);
        axis.setStrokeWidth(1 * d);
        axis.setColor(0xFF24334F);

        polyFill.setStyle(Paint.Style.FILL);
        polyFill.setColor(0x5535E0D0);
        polyLine.setStyle(Paint.Style.STROKE);
        polyLine.setStrokeWidth(2.2f * d);
        polyLine.setColor(Ui.CYAN);
        polyLine.setStrokeJoin(Paint.Join.ROUND);

        dot.setStyle(Paint.Style.FILL);
        dot.setColor(Ui.CYAN);
        dot.setShadowLayer(4 * d, 0, 0, Ui.CYAN);

        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        label.setColor(Ui.SUB);

        labelSub.setTextAlign(Paint.Align.CENTER);
        labelSub.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelSub.setColor(Ui.TEXT);

        centerTxt.setTextAlign(Paint.Align.CENTER);
        centerTxt.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        centerTxt.setColor(Ui.DIM);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public void setData(String[] names, float[] scores) {
        this.names = names == null ? new String[0] : names;
        this.scores = scores == null ? new float[0] : scores;
        invalidate();
    }

    private float[] pt(float cx, float cy, float R, int i, float v) {
        int n = scores.length;
        double a = -Math.PI / 2 + 2 * Math.PI * i / n;
        float rr = R * Math.max(0, Math.min(100, v)) / 100f;
        return new float[]{cx + (float) (Math.cos(a) * rr), cy + (float) (Math.sin(a) * rr)};
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int n = Math.min(names.length, scores.length);
        if (n < 3) return;
        float w = getWidth(), h = getHeight();
        float R = Math.min(Math.min(w, h) * 0.5f - 44 * d, h * 0.5f - 48 * d);
        if (R < 20 * d) R = Math.max(10 * d, Math.min(w, h) * 0.3f);
        float cx = w * 0.5f, cy = h * 0.5f;

        // rings
        for (int k = 1; k <= 4; k++) {
            path.reset();
            for (int i = 0; i < n; i++) {
                double a = -Math.PI / 2 + 2 * Math.PI * i / n;
                float x = cx + (float) (Math.cos(a) * R * k / 4f);
                float y = cy + (float) (Math.sin(a) * R * k / 4f);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, k == 4 ? gridFill : grid);
            if (k == 4) c.drawPath(path, grid);
        }
        // 76 (良好线) ring
        path.reset();
        for (int i = 0; i < n; i++) {
            double a = -Math.PI / 2 + 2 * Math.PI * i / n;
            float x = cx + (float) (Math.cos(a) * R * 0.76f);
            float y = cy + (float) (Math.sin(a) * R * 0.76f);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        c.drawPath(path, good);

        // axes + vertex labels
        label.setTextSize(11.5f * d);
        labelSub.setTextSize(12.5f * d);
        label.setTextAlign(Paint.Align.CENTER);
        labelSub.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < n; i++) {
            double a = -Math.PI / 2 + 2 * Math.PI * i / n;
            float ex = cx + (float) (Math.cos(a) * R);
            float ey = cy + (float) (Math.sin(a) * R);
            c.drawLine(cx, cy, ex, ey, axis);

            float lx = cx + (float) (Math.cos(a) * (R + 24 * d));
            float ly = cy + (float) (Math.sin(a) * (R + 24 * d));
            float base = ly + 2 * d;
            c.drawText(names[i], lx, base, label);
            c.drawText(String.valueOf(Math.round(scores[i])), lx, base + 14 * d, labelSub);
        }

        // polygon
        path.reset();
        for (int i = 0; i < n; i++) {
            float[] p = pt(cx, cy, R, i, scores[i]);
            if (i == 0) path.moveTo(p[0], p[1]);
            else path.lineTo(p[0], p[1]);
        }
        path.close();
        c.drawPath(path, polyFill);
        c.drawPath(path, polyLine);
        for (int i = 0; i < n; i++) {
            float[] p = pt(cx, cy, R, i, scores[i]);
            c.drawCircle(p[0], p[1], 3.4f * d, dot);
        }
    }
}
